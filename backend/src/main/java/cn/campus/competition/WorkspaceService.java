package cn.campus.competition;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static cn.campus.competition.Models.*;

@Service
class WorkspaceService {
    record Member(String username, String name, String role) {}
    record Task(long id, String title, String details, String assignee, String name, LocalDate dueDate,
                String status, long version) {}
    record TaskInput(String title, String details, String assignee, LocalDate dueDate, String status, Long version) {}
    record Entry(long id, String author, String name, String content, boolean message, LocalDateTime createdAt) {}
    record Message(String content) {}
    record Board(String title, String competition, String owner, boolean hidden, List<String> slots,
                 List<Member> members, List<Task> tasks, List<Entry> feed) {}

    private static final Map<String, String> STATES = Map.of("TODO", "待办", "DOING", "进行中", "DONE", "已完成");
    private static final String TASK_SQL = """
            SELECT t.*, p.display_name FROM preparation_task t
            JOIN member_profile p ON p.username=t.assignee WHERE t.team_id=?
            """;
    private final JdbcClient db;
    private final CompetitionService competition;
    private final PortalService portal;

    WorkspaceService(JdbcClient db, CompetitionService competition, PortalService portal) {
        this.db = db;
        this.competition = competition;
        this.portal = portal;
    }

    // Share the recruitment row lock with admission, departure and moderation operations.
    Detail authorize(long id, String actor, boolean writing) {
        if (writing) {
            db.sql("SELECT id FROM recruitment WHERE id=? FOR UPDATE").param(id).query(Long.class).optional()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到该队伍"));
        }
        Detail detail = competition.detail(id, actor);
        if (!detail.team().owner().equals(actor) &&
                detail.roster().stream().noneMatch(m -> m.username().equals(actor))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "只有队长和已录取的在队成员可以进入备赛空间");
        }
        if (writing && detail.team().hidden()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "招募已下架，备赛空间暂时只读");
        }
        return detail;
    }

    private List<Member> members(Detail detail) {
        Team team = detail.team();
        List<Member> members = new ArrayList<>();
        members.add(new Member(team.owner(), team.ownerName(), "队长"));
        for (RosterMember m : detail.roster()) {
            String role = team.roles().stream().filter(r -> r.id() == m.roleId())
                    .map(Role::name).findFirst().orElse("队员");
            members.add(new Member(m.username(), m.name(), role));
        }
        return members;
    }

    @Transactional(readOnly = true)
    public Board board(long id, String actor) {
        return snapshot(authorize(id, actor, false));
    }

    List<Task> tasks(long id) {
        return db.sql(TASK_SQL + " ORDER BY t.due_date, t.id").param(id)
                .query(WorkspaceService::task).list();
    }

    private Board snapshot(Detail detail) {
        Team team = detail.team();
        List<Task> tasks = tasks(team.id());
        List<Entry> feed = db.sql("""
                SELECT f.*, p.display_name FROM preparation_feed f JOIN member_profile p ON p.username=f.author
                WHERE f.team_id=? ORDER BY f.id DESC LIMIT 50
                """).param(team.id()).query((row, i) -> new Entry(row.getLong("id"), row.getString("author"),
                row.getString("display_name"), row.getString("content"), row.getBoolean("is_message"),
                row.getObject("created_at", LocalDateTime.class))).list();
        return new Board(team.title(), team.competition(), team.owner(), team.hidden(), detail.commonSlots(),
                members(detail), tasks, feed);
    }

    private static Task task(java.sql.ResultSet row, int i) throws java.sql.SQLException {
        return new Task(row.getLong("id"), row.getString("title"), row.getString("details"),
                row.getString("assignee"), row.getString("display_name"), row.getObject("due_date", LocalDate.class),
                row.getString("status"), row.getLong("revision"));
    }

    private Task existing(long id, long taskId, Long version) {
        Task current = db.sql(TASK_SQL + " AND t.id=?").params(id, taskId).query(WorkspaceService::task)
                .optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "任务不存在，请刷新看板"));
        if (!Objects.equals(version, current.version())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "任务已被其他成员修改，请刷新看板后重新操作");
        }
        return current;
    }

    @Transactional
    public Board save(long id, String actor, Long taskId, TaskInput input) {
        Detail detail = authorize(id, actor, true);
        Team team = detail.team();
        Task old = taskId == null ? null : existing(id, taskId, input.version());
        if (!actor.equals(team.owner()) && (old == null || !old.assignee().equals(actor)
                || !old.title().equals(input.title()) || !old.details().equals(input.details())
                || !old.assignee().equals(input.assignee()) || !old.dueDate().equals(input.dueDate()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "队员只能调整自己负责的任务进度");
        }
        String title = text(input.title(), 80, true, "任务标题");
        String notes = text(input.details(), 600, false, "任务说明");
        Member assignee = members(detail).stream().filter(m -> m.username().equals(input.assignee()))
                .findFirst().orElseThrow(() -> bad("负责人须为当前在队成员"));
        if (portal.access(assignee.username()).suspended()) throw bad("该成员账号已停用，请重新选择负责人");
        if (input.dueDate() == null || input.dueDate().getYear() > 9999 ||
                ((old == null || !input.dueDate().equals(old.dueDate())) && input.dueDate().isBefore(LocalDate.now()))) {
            throw bad("请选择今天或之后的截止日期");
        }
        if (input.status() == null || !STATES.containsKey(input.status())) throw bad("请选择有效的任务状态");
        String event;
        if (old == null) {
            db.sql("""
                    INSERT INTO preparation_task(team_id,title,details,assignee,due_date,status)
                    VALUES (?,?,?,?,?,?)
                    """).params(id, title, notes, assignee.username(), input.dueDate(), input.status()).update();
            event = "创建任务「" + title + "」，由" + assignee.name() + "负责";
        } else {
            db.sql("""
                    UPDATE preparation_task SET title=?, details=?, assignee=?, due_date=?, status=?, revision=revision+1
                    WHERE team_id=? AND id=?
                    """).params(title, notes, assignee.username(), input.dueDate(), input.status(), id, taskId).update();
            event = "更新「" + title + "」，" + assignee.name() + "负责，" + STATES.get(input.status());
            if (!actor.equals(old.assignee()) && !old.assignee().equals(assignee.username())
                    && detail.roster().stream().anyMatch(m -> m.username().equals(old.assignee()))) {
                portal.notify(old.assignee(), id, "备赛任务转交", "「" + team.title() + "」的任务「" + old.title() + "」已转交。");
            }
        }
        append(id, actor, event, false);
        String recipient = actor.equals(team.owner()) ? assignee.username() : team.owner();
        if (!actor.equals(recipient)) {
            portal.notify(recipient, id, old == null ? "备赛任务分配" : "备赛任务更新",
                    "「" + team.title() + "」" + event + "，截止日期为 " + input.dueDate() + "。");
        }
        return snapshot(detail);
    }

    @Transactional
    public Board delete(long id, String actor, long taskId, long version) {
        Detail detail = authorize(id, actor, true);
        if (!actor.equals(detail.team().owner())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅队长可删除任务");
        }
        Task task = existing(id, taskId, version);
        db.sql("DELETE FROM preparation_task WHERE team_id=? AND id=?").params(id, taskId).update();
        append(id, actor, "删除任务「" + task.title() + "」", false);
        if (detail.roster().stream().anyMatch(m -> m.username().equals(task.assignee()))) {
            portal.notify(task.assignee(), id, "备赛任务删除", "「" + detail.team().title() + "」的任务「" + task.title() + "」已删除。");
        }
        return snapshot(detail);
    }

    @Transactional
    public Board message(long id, String actor, Message input) {
        Detail detail = authorize(id, actor, true);
        append(id, actor, text(input.content(), 500, true, "留言"), true);
        for (Member member : members(detail)) {
            if (!member.username().equals(actor)) {
                portal.notify(member.username(), id, "备赛空间有新留言", "「" + detail.team().title() + "」的队友发布了一条留言。");
            }
        }
        return snapshot(detail);
    }

    private void append(long id, String actor, String content, boolean message) {
        db.sql("INSERT INTO preparation_feed(team_id,author,content,is_message) VALUES (?,?,?,?)")
                .params(id, actor, content, message).update();
    }

    private static String text(String raw, int limit, boolean required, String label) {
        String value = raw == null ? "" : raw.strip();
        if (required && value.isBlank()) throw bad("请填写" + label);
        if (value.length() > limit) throw bad(label + "最多 " + limit + " 字");
        return value;
    }

    private static ResponseStatusException bad(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
