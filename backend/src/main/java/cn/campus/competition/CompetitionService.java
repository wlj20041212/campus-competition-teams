package cn.campus.competition;

import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static cn.campus.competition.Models.*;

@Service
class CompetitionService {
    static final List<String> CATEGORIES = List.of("软件开发", "人工智能", "创新创业", "数据分析", "视觉设计", "其他");
    private static final String TEAM_SELECT = """
            SELECT r.*, p.display_name AS owner_name, s.closed, s.hidden
            FROM recruitment r JOIN member_profile p ON r.owner = p.username
            LEFT JOIN recruitment_state s ON s.team_id = r.id
            """;
    private static final String APPLICATION_SELECT = """
            SELECT a.*, p.display_name FROM team_application a
            JOIN member_profile p ON a.applicant = p.username
            """;
    private final JdbcClient db;
    private final PortalService portal;
    private final EmailVerificationService email;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();

    CompetitionService(JdbcClient db, PortalService portal, EmailVerificationService email) {
        this.db = db;
        this.portal = portal;
        this.email = email;
    }

    @Transactional
    public Profile register(Registration input) {
        String username = EmailVerificationService.account(input.username(), input.accountType());
        validatePassword(input.password());
        String address = email.verify(username, input.accountType(), input.email(), input.code());
        createAccount(input);
        email.save(username, input.accountType(), address);
        return profile(username);
    }

    void createAccount(Registration input) {
        String username = PortalService.username(input.username());
        validatePassword(input.password());
        try {
            db.sql("""
                    INSERT INTO member_profile(username, password_hash, display_name, major, bio, skills, availability)
                    VALUES (?, ?, ?, ?, '', '', '')
                    """).params(username, passwords.encode(input.password()), text(input.name(), 32, "姓名"),
                    optional(input.major(), 60, "专业")).update();
        } catch (DuplicateKeyException duplicate) {
            throw conflict("这个账号已被使用");
        }
    }

    Login login(Credentials input) {
        if (input.username() != null && input.password() != null
                && input.password().getBytes(StandardCharsets.UTF_8).length <= 72) {
            String username = input.username().trim().toLowerCase(Locale.ROOT);
            record CredentialState(String passwordHash, boolean suspended, long version) {}
            var stored = db.sql("""
                    SELECT p.password_hash,a.suspended,a.session_version FROM member_profile p
                    LEFT JOIN member_access a ON a.username=p.username WHERE p.username=?
                    """).param(username).query((row, i) -> new CredentialState(row.getString("password_hash"),
                    row.getBoolean("suspended"), row.getLong("session_version"))).optional();
            if (stored.isPresent() && !stored.get().suspended() && passwords.matches(input.password(), stored.get().passwordHash())) {
                return new Login(profile(username), stored.get().version());
            }
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "账号或密码有误");
    }

    @Transactional
    public void reset(PasswordReset input) {
        String username = PortalService.username(input.username());
        validatePassword(input.password());
        try {
            portal.lockAccount(username);
        } catch (ResponseStatusException missingAccount) {
            if (missingAccount.getStatusCode() != HttpStatus.NOT_FOUND) throw missingAccount;
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "代码无效、已过期或已使用");
        }
        portal.consume(username, "RESET", input.code());
        db.sql("UPDATE member_profile SET password_hash=? WHERE username=?")
                .params(passwords.encode(input.password()), username).update();
        portal.expireSessionsAndResetCodes(username);
        portal.notify(username, null, "密码已重置", "下次登录请使用新密码。");
    }

    Profile profile(String username) {
        return db.sql("""
                SELECT p.*, a.is_admin, a.verified, i.account_type, i.email FROM member_profile p
                LEFT JOIN member_access a ON a.username=p.username
                LEFT JOIN member_identity i ON i.username=p.username WHERE p.username=?
                """).param(username)
                .query((row, i) -> readProfile(row)).optional().orElseThrow(() -> missing("找不到该用户"));
    }

    Profile publicProfile(String username) {
        Profile profile = profile(username);
        return new Profile(profile.username(), profile.name(), profile.major(), profile.bio(), profile.skills(), List.of(),
                profile.verified(), false, profile.accountType(), null, false);
    }

    Profile updateProfile(String username, ProfileInput input) {
        db.sql("""
                UPDATE member_profile SET display_name=?, major=?, bio=?, skills=?, availability=? WHERE username=?
                """).params(text(input.name(), 32, "姓名"), optional(input.major(), 60, "专业"),
                optional(input.bio(), 300, "简介"), join(skills(input.skills(), false)), join(slots(input.slots(), false)),
                username).update();
        return profile(username);
    }

    List<Profile> members() {
        return db.sql("""
                SELECT p.username FROM member_profile p LEFT JOIN member_access a ON a.username=p.username
                JOIN member_identity i ON i.username=p.username
                WHERE p.skills <> '' AND COALESCE(a.suspended, FALSE)=FALSE AND i.email IS NOT NULL
                ORDER BY p.username LIMIT 24
                """)
                .query(String.class).list().stream().map(this::publicProfile).toList();
    }

    List<Team> teams() {
        return db.sql(TEAM_SELECT + " WHERE COALESCE(s.hidden, FALSE)=FALSE ORDER BY r.id DESC")
                .query((row, i) -> readTeam(row)).list().stream().map(this::withRoles).toList();
    }

    List<Team> adminTeams() {
        return db.sql(TEAM_SELECT + " ORDER BY r.id DESC").query((row, i) -> readTeam(row))
                .list().stream().map(this::withRoles).toList();
    }

    @Transactional
    public void favorite(long id, String username, boolean saved) {
        lock(id);
        if (saved && team(id).hidden()) throw missing("找不到该招募");
        db.sql("DELETE FROM team_favorite WHERE team_id=? AND username=?").params(id, username).update();
        if (saved) {
            db.sql("INSERT INTO team_favorite(team_id, username) VALUES (?, ?)").params(id, username).update();
        }
    }

    List<Fit> discovery(String username) {
        Profile profile = profile(username);
        var saved = new java.util.HashSet<>(db.sql("SELECT team_id FROM team_favorite WHERE username=?")
                .param(username).query(Long.class).list());
        var statuses = new java.util.HashMap<Long, String>();
        var occupied = new java.util.HashMap<Long, List<List<String>>>();
        db.sql("SELECT team_id, applicant, status, availability FROM team_application WHERE applicant=? OR status='APPROVED'")
                .param(username).query((row, i) -> {
                    long id = row.getLong("team_id");
                    if (username.equals(row.getString("applicant"))) statuses.put(id, row.getString("status"));
                    if ("APPROVED".equals(row.getString("status"))) {
                        occupied.computeIfAbsent(id, key -> new ArrayList<>()).add(split(row.getString("availability")));
                    }
                    return id;
                }).list();
        Application candidate = new Application(0, username, profile.name(), "", profile.skills(), profile.slots(), "PENDING", null);
        return teams().stream().map(team -> {
            var common = new ArrayList<>(team.slots());
            common.retainAll(profile.slots());
            occupied.getOrDefault(team.id(), List.of()).forEach(common::retainAll);
            List<Long> roles = team.roles().stream().filter(r -> r.filled() < r.seats() && TeamMatcher.qualifies(candidate, r))
                    .map(Role::id).toList();
            String status = statuses.get(team.id());
            String reason = eligibility(team, candidate, status, common, roles);
            return new Fit(team.id(), saved.contains(team.id()), status, common, roles, reason);
        }).toList();
    }

    private static String eligibility(Team team, Application candidate, String status, List<String> common, List<Long> roles) {
        if (team.owner().equals(candidate.username())) return "我发布的";
        if (status != null && !List.of("LEFT", "WITHDRAWN").contains(status)) return "已提交申请";
        if (team.closed() || team.deadline().isBefore(LocalDate.now())) return "招募已结束";
        if (team.roles().stream().noneMatch(r -> r.filled() < r.seats())) return "岗位已满";
        if (candidate.skills().isEmpty() || candidate.slots().isEmpty()) return "请完善技能和空闲时段";
        if (roles.isEmpty()) return "技能暂不匹配";
        if (common.isEmpty()) return "暂无共同空闲时段";
        return null;
    }

    Team team(long id) {
        Team team = db.sql(TEAM_SELECT + " WHERE r.id = ?").param(id).query((row, i) -> readTeam(row))
                .optional().orElseThrow(() -> missing("找不到该招募"));
        return withRoles(team);
    }

    Detail detail(long id, String username) {
        Team team = team(id);
        boolean owner = team.owner().equals(username);
        Application mine = username == null ? null : application(id, username);
        if (team.hidden() && !owner && mine == null && (username == null || !portal.access(username).admin())) {
            throw missing("找不到该招募");
        }
        boolean rosterAccess = owner || (mine != null && mine.status().equals("APPROVED"));
        List<Application> applications = rosterAccess ? applications(id) : List.of();
        List<RosterMember> roster = applications.stream().filter(a -> a.status().equals("APPROVED"))
                .map(a -> new RosterMember(a.username(), a.name(), a.roleId())).toList();
        return new Detail(team, mine, owner ? applications : List.of(), roster,
                rosterAccess ? rosterSlots(team, applications) : List.of());
    }

    Dashboard dashboard(String username) {
        List<Team> owned = db.sql(TEAM_SELECT + " WHERE r.owner = ? ORDER BY r.id DESC").param(username)
                .query((row, i) -> readTeam(row)).list().stream().map(this::withRoles).toList();
        record ApplicationState(long teamId, String status) {}
        List<AppliedTeam> applied = db.sql("SELECT team_id, status FROM team_application WHERE applicant = ? ORDER BY id DESC")
                .param(username).query((row, i) -> new ApplicationState(row.getLong("team_id"), row.getString("status")))
                .list().stream().map(state -> new AppliedTeam(team(state.teamId()), state.status())).toList();
        return new Dashboard(owned, applied);
    }

    @Transactional
    public Team create(String owner, TeamInput input) {
        input = validateTeam(input);
        require(input.roles().stream().allMatch(role -> role.id() == null), "新招募不能引用已有岗位");
        var key = new GeneratedKeyHolder();
        db.sql("""
                INSERT INTO recruitment(owner, title, competition, category, deadline, description, availability)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """).params(owner, input.title(), input.competition(), input.category(), input.deadline(), input.description(),
                join(input.slots())).update(key, "id");
        long id = Objects.requireNonNull(key.getKey()).longValue();
        for (RoleInput role : input.roles()) {
            insertRole(id, role);
        }
        return team(id);
    }

    @Transactional
    public Team update(long id, String username, TeamInput input) {
        lock(id);
        Team team = ownedTeam(id, username);
        requireManageable(team);
        TeamInput changes = validateTeam(input);
        List<Application> applicants = applications(id);
        List<Application> roster = applicants.stream().filter(application -> application.status().equals("APPROVED")).toList();
        require(changes.slots().stream().anyMatch(slot -> roster.stream().allMatch(a -> a.slots().contains(slot))),
                "修改后须保留至少一个全队共同空闲时段");
        for (RoleInput role : changes.roles()) {
            require(role.id() == null || team.roles().stream().anyMatch(existing -> existing.id() == role.id()),
                    "岗位不属于该招募");
        }
        for (Role role : team.roles()) {
            RoleInput revised = changes.roles().stream().filter(r -> Objects.equals(r.id(), role.id())).findFirst().orElse(null);
            if (revised == null) {
                require(role.filled() == 0, "无法移除已有录取成员的岗位");
            } else {
                require(revised.seats() >= role.filled(), "岗位人数不能少于已录取人数");
                Role updatedRole = new Role(role.id(), revised.name(), revised.skills(), revised.seats(), role.filled());
                require(roster.stream().filter(a -> Objects.equals(a.roleId(), role.id()))
                        .allMatch(a -> TeamMatcher.qualifies(a, updatedRole)), "修改后的技能要求须兼容已录取成员");
            }
        }
        db.sql("""
                UPDATE recruitment SET title=?, competition=?, category=?, deadline=?, description=?, availability=?
                WHERE id=?
                """).params(changes.title(), changes.competition(), changes.category(), changes.deadline(), changes.description(),
                join(changes.slots()), id).update();
        for (Role existing : team.roles()) {
            if (changes.roles().stream().noneMatch(r -> Objects.equals(r.id(), existing.id()))) {
                db.sql("DELETE FROM recruitment_role WHERE id=?").param(existing.id()).update();
            } else {
                db.sql("UPDATE recruitment_role SET role_name=? WHERE id=?")
                        .params(UUID.randomUUID().toString().substring(0, 32), existing.id()).update();
            }
        }
        for (RoleInput role : changes.roles()) {
            if (role.id() == null) {
                insertRole(id, role);
            } else {
                db.sql("UPDATE recruitment_role SET role_name=?, required_skills=?, seats=? WHERE id=?")
                        .params(role.name(), join(role.skills()), role.seats(), role.id()).update();
            }
        }
        applicants.stream().filter(a -> a.status().equals("PENDING") || a.status().equals("APPROVED"))
                .forEach(a -> portal.notify(a.username(), id, "招募已更新", "「" + changes.title() + "」的队长更新了招募信息。"));
        return team(id);
    }

    @Transactional
    public void close(long id, String username) {
        lock(id);
        Team team = ownedTeam(id, username);
        if (team.closed()) {
            return;
        }
        ensureTeamState(id);
        db.sql("UPDATE recruitment_state SET closed=TRUE WHERE team_id=?").param(id).update();
        List<Application> pending = applications(id).stream().filter(a -> a.status().equals("PENDING")).toList();
        db.sql("UPDATE team_application SET status='CLOSED' WHERE team_id=? AND status='PENDING'").param(id).update();
        pending.forEach(a -> portal.notify(a.username(), id, "招募已关闭", "「" + team.title() + "」已关闭，你的申请已结束。"));
    }

    @Transactional
    public void moderate(long id, String admin, boolean hidden) {
        portal.requireAdmin(admin);
        lock(id);
        Team team = team(id);
        if (team.hidden() == hidden) {
            return;
        }
        ensureTeamState(id);
        db.sql("UPDATE recruitment_state SET hidden=? WHERE team_id=?").params(hidden, id).update();
        portal.notify(team.owner(), id, hidden ? "招募已下架" : "招募已恢复",
                "「" + team.title() + "」已由管理员" + (hidden ? "下架。" : "恢复展示。"));
    }

    private void ensureTeamState(long id) {
        db.sql("""
                INSERT INTO recruitment_state(team_id) SELECT id FROM recruitment
                WHERE id=? AND NOT EXISTS (SELECT 1 FROM recruitment_state WHERE team_id=recruitment.id)
                """).param(id).update();
    }

    private void insertRole(long id, RoleInput role) {
        db.sql("INSERT INTO recruitment_role(team_id, role_name, required_skills, seats) VALUES (?, ?, ?, ?)")
                .params(id, role.name(), join(role.skills()), role.seats()).update();
    }

    private static TeamInput validateTeam(TeamInput input) {
        require(input.category() != null && CATEGORIES.contains(input.category()), "请选择赛事类别");
        require(input.deadline() != null && !input.deadline().isBefore(LocalDate.now()), "截止日期不能早于今天");
        require(input.roles() != null && !input.roles().isEmpty() && input.roles().size() <= 6, "请填写 1–6 种岗位");
        List<RoleInput> roles = new ArrayList<>();
        for (RoleInput role : input.roles()) {
            require(role != null, "岗位不能为空");
            String name = text(role.name(), 32, "岗位名称");
            require(roles.stream().noneMatch(r -> r.name().equalsIgnoreCase(name)), "岗位名称不能重复");
            require(role.id() == null || roles.stream().noneMatch(r -> role.id().equals(r.id())), "不能重复提交同一岗位");
            require(role.seats() >= 1 && role.seats() <= 5, "单个岗位可招募 1–5 人");
            roles.add(new RoleInput(role.id(), name, skills(role.skills(), true), role.seats()));
        }
        return new TeamInput(text(input.title(), 80, "招募标题"), text(input.competition(), 80, "赛事名称"),
                input.category(), input.deadline(), text(input.description(), 1200, "招募说明"), slots(input.slots(), true), roles);
    }

    @Transactional
    public Application apply(long id, String username, ApplyInput input) {
        lock(id);
        Team team = team(id);
        requireManageable(team);
        require(!team.owner().equals(username), "队长无需申请自己的招募");
        require(!team.deadline().isBefore(LocalDate.now()), "招募已截止");
        Application previous = application(id, username);
        if (previous != null && !List.of("WITHDRAWN", "LEFT").contains(previous.status())) {
            throw conflict("你已经提交过申请");
        }
        Profile profile = profile(username);
        require(!profile.skills().isEmpty() && !profile.slots().isEmpty(), "请先在个人资料填写技能和每周空闲时段");
        List<String> commonSlots = rosterSlots(team, applications(id));
        Application candidate = new Application(0, username, profile.name(), optional(input.message(), 300, "申请说明"),
                profile.skills(), profile.slots(), "PENDING", null);
        require(candidate.slots().stream().anyMatch(commonSlots::contains), "你的空闲时段与当前队伍没有交集");
        require(team.roles().stream().anyMatch(r -> r.filled() < r.seats() && TeamMatcher.qualifies(candidate, r)),
                "当前空缺岗位与你的技能条件不匹配");
        if (previous != null) {
            db.sql("DELETE FROM team_application WHERE id=?").param(previous.id()).update();
        }
        db.sql("""
                INSERT INTO team_application(team_id, applicant, message, skills, availability, status)
                VALUES (?, ?, ?, ?, ?, 'PENDING')
                """).params(id, username, candidate.message(), join(candidate.skills()), join(candidate.slots())).update();
        portal.notify(team.owner(), id, "收到新申请", "「" + team.title() + "」收到一份新的组队申请。");
        return application(id, username);
    }

    @Transactional
    public Application cancelApplication(long id, String username, boolean leaving) {
        lock(id);
        Team team = team(id);
        Application previous = application(id, username);
        String expected = leaving ? "APPROVED" : "PENDING";
        if (previous == null || !expected.equals(previous.status())) {
            throw conflict("这份申请的状态已变化，请刷新页面");
        }
        String status = leaving ? "LEFT" : "WITHDRAWN";
        db.sql("UPDATE team_application SET status=?, assigned_role=NULL WHERE id=?")
                .params(status, previous.id()).update();
        portal.notify(team.owner(), id, leaving ? "成员退出队伍" : "申请人撤回申请", leaving
                ? previous.name() + "退出了队伍「" + team.title() + "」。"
                : previous.name() + "撤回了对「" + team.title() + "」的申请。");
        return application(id, username);
    }

    @Transactional
    public Application review(long id, long applicationId, String username, ReviewInput input) {
        lock(id);
        Team team = ownedTeam(id, username);
        requireManageable(team);
        List<Application> applications = applications(id);
        Application application = applications.stream().filter(a -> a.id() == applicationId).findFirst()
                .orElseThrow(() -> missing("找不到该申请"));
        if (!application.status().equals("PENDING")) {
            throw conflict("该申请已审核，请刷新页面");
        }
        if ("REJECT".equals(input.action())) {
            db.sql("UPDATE team_application SET status='REJECTED' WHERE id=?").param(applicationId).update();
            portal.notify(application.username(), id, "申请未通过", "「" + team.title() + "」的队长审核了你的申请。");
        } else {
            require("APPROVE".equals(input.action()) && input.roleId() != null, "请指定要录取的岗位");
            Role role = team.roles().stream().filter(r -> r.id() == input.roleId()).findFirst()
                    .orElseThrow(() -> missing("找不到该岗位"));
            if (role.filled() >= role.seats()) {
                throw conflict("该岗位已招满");
            }
            require(TeamMatcher.qualifies(application, role), "该申请人不满足岗位技能要求");
            require(application.slots().stream().anyMatch(rosterSlots(team, applications)::contains),
                    "录取后队伍将没有共同空闲时段");
            db.sql("UPDATE team_application SET status='APPROVED', assigned_role=? WHERE id=?")
                    .params(role.id(), applicationId).update();
            portal.notify(application.username(), id, "组队申请已录取", "你已加入「" + team.title() + "」，岗位为" + role.name() + "。");
        }
        return application(id, application.username());
    }

    Match match(long id, String username) {
        Team team = ownedTeam(id, username);
        requireManageable(team);
        return TeamMatcher.recommend(team, applications(id));
    }

    @Transactional
    public void approvePlan(long id, String username, Match proposal) {
        lock(id);
        Match current = match(id, username);
        if (!current.equals(proposal) || current.assignments().isEmpty()) {
            throw conflict("推荐阵容已变化，请刷新并重新生成岗位建议");
        }
        for (Assignment assignment : current.assignments()) {
            review(id, assignment.applicationId(), username, new ReviewInput("APPROVE", assignment.roleId()));
        }
    }

    private static void requireManageable(Team team) {
        if (team.closed() || team.hidden()) {
            throw conflict(team.closed() ? "招募已关闭" : "招募已下架");
        }
    }

    private Team ownedTeam(long id, String username) {
        Team team = team(id);
        if (!team.owner().equals(username)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只有队长可以管理申请");
        }
        return team;
    }

    private void lock(long id) {
        db.sql("SELECT id FROM recruitment WHERE id = ? FOR UPDATE").param(id).query(Long.class).optional()
                .orElseThrow(() -> missing("找不到该招募"));
    }

    private Team withRoles(Team team) {
        List<Role> roles = db.sql("""
                SELECT r.*, (SELECT COUNT(*) FROM team_application a
                    WHERE a.assigned_role = r.id AND a.status = 'APPROVED') AS filled
                FROM recruitment_role r WHERE r.team_id = ? ORDER BY r.id
                """).param(team.id()).query((row, i) -> new Role(row.getLong("id"), row.getString("role_name"),
                split(row.getString("required_skills")), row.getInt("seats"), row.getInt("filled"))).list();
        return new Team(team.id(), team.owner(), team.ownerName(), team.title(), team.competition(), team.category(),
                team.deadline(), team.description(), team.slots(), roles, team.closed(), team.hidden());
    }

    List<Application> applications(long teamId) {
        return db.sql(APPLICATION_SELECT + " WHERE a.team_id = ? ORDER BY a.id").param(teamId)
                .query((row, i) -> readApplication(row)).list();
    }

    private Application application(long teamId, String username) {
        return db.sql(APPLICATION_SELECT + " WHERE a.team_id = ? AND a.applicant = ?").params(teamId, username)
                .query((row, i) -> readApplication(row)).optional().orElse(null);
    }

    private static Profile readProfile(ResultSet row) throws SQLException {
        boolean admin = row.getBoolean("is_admin");
        String address = row.getString("email");
        return new Profile(row.getString("username"), row.getString("display_name"), row.getString("major"),
                row.getString("bio"), split(row.getString("skills")), split(row.getString("availability")),
                row.getBoolean("verified"), admin, PortalService.accountType(admin, row.getString("account_type")),
                address, !admin && address == null);
    }

    private static Team readTeam(ResultSet row) throws SQLException {
        return new Team(row.getLong("id"), row.getString("owner"), row.getString("owner_name"), row.getString("title"),
                row.getString("competition"), row.getString("category"), row.getObject("deadline", LocalDate.class),
                row.getString("description"), split(row.getString("availability")), List.of(),
                row.getBoolean("closed"), row.getBoolean("hidden"));
    }

    private static Application readApplication(ResultSet row) throws SQLException {
        return new Application(row.getLong("id"), row.getString("applicant"), row.getString("display_name"),
                row.getString("message"), split(row.getString("skills")), split(row.getString("availability")),
                row.getString("status"), row.getObject("assigned_role", Long.class));
    }

    private static List<String> rosterSlots(Team team, List<Application> applications) {
        List<String> slots = new ArrayList<>(team.slots());
        applications.stream().filter(a -> a.status().equals("APPROVED")).forEach(a -> slots.retainAll(a.slots()));
        return slots;
    }

    private static List<String> skills(List<String> values, boolean required) {
        List<String> result = values == null ? List.of() : values.stream().map(v -> text(v, 24, "技能"))
                .distinct().toList();
        require(result.size() <= 12 && (!required || !result.isEmpty()), "请填写所需技能，最多 12 项");
        require(result.stream().noneMatch(v -> v.contains("\n") || v.contains("\r")), "技能名称不能换行");
        return result;
    }

    private static List<String> slots(List<String> values, boolean required) {
        List<String> result = values == null ? List.of() : values.stream().distinct().toList();
        require((!required || !result.isEmpty()) && result.stream().allMatch(v -> v != null && v.matches("[1-7]-[0-2]")),
                "请选择有效的每周空闲时段");
        return result.stream().sorted().toList();
    }

    private static String text(String value, int limit, String name) {
        String result = optional(value, limit, name);
        require(!result.isEmpty(), "请填写" + name);
        return result;
    }

    private static void validatePassword(String password) {
        require(password != null && password.length() >= 8
                && password.getBytes(StandardCharsets.UTF_8).length <= 72, "密码须至少 8 位且不超过 72 字节");
    }

    private static String optional(String value, int limit, String name) {
        String result = value == null ? "" : value.strip();
        require(result.length() <= limit, name + "最多 " + limit + " 字");
        return result;
    }

    private static String join(List<String> values) {
        return String.join("\n", values);
    }

    private static List<String> split(String value) {
        return value.isEmpty() ? List.of() : Arrays.asList(value.split("\n"));
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private static ResponseStatusException missing(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
