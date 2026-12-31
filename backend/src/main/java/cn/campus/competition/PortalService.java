package cn.campus.competition;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static cn.campus.competition.Models.*;

@Service
class PortalService {
    private final JdbcClient db;

    PortalService(JdbcClient db) {
        this.db = db;
    }

    record Access(boolean admin, boolean verified, boolean suspended, long version, boolean bindingRequired) {}

    Access access(String username) {
        return db.sql("""
                SELECT a.*, i.email FROM member_access a
                LEFT JOIN member_identity i ON i.username=a.username WHERE a.username=?
                """).param(username)
                .query((row, i) -> new Access(row.getBoolean("is_admin"), row.getBoolean("verified"),
                        row.getBoolean("suspended"), row.getLong("session_version"),
                        !row.getBoolean("is_admin") && row.getString("email") == null))
                .optional().orElse(new Access(false, false, false, 0, true));
    }

    void requireAdmin(String username) {
        Access access = access(username);
        if (!access.admin() || access.suspended()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅管理员可以执行此操作");
        }
    }

    List<AccountSummary> accounts() {
        return db.sql("""
                SELECT m.username,m.display_name,m.major,a.verified,a.is_admin,a.suspended,i.account_type,i.email
                FROM member_profile m LEFT JOIN member_access a ON a.username=m.username
                LEFT JOIN member_identity i ON i.username=m.username
                ORDER BY m.username
                """).query((row, i) -> new AccountSummary(row.getString("username"), row.getString("display_name"),
                row.getString("major"), row.getBoolean("verified"), row.getBoolean("is_admin"),
                row.getBoolean("suspended"), accountType(row.getBoolean("is_admin"), row.getString("account_type")),
                row.getString("email"))).list();
    }

    static String accountType(boolean admin, String type) {
        return admin ? "ADMIN" : type == null ? "LEGACY" : type;
    }

    @Transactional
    public void suspend(String admin, String username, boolean suspended) {
        requireAdmin(admin);
        lockAccount(username);
        if (access(username).admin()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "管理员账号不能在此处停用");
        }
        ensureAccess(username);
        db.sql("""
                UPDATE member_access SET suspended=?, session_version=session_version+1
                WHERE username=? AND suspended<>?
                """).params(suspended, username, suspended).update();
    }

    @Transactional
    public IssuedCode issue(String admin, IssueCode input) {
        requireAdmin(admin);
        String username = username(input.username());
        boolean accountExists = db.sql("SELECT COUNT(*) FROM member_profile WHERE username=?")
                .param(username).query(Integer.class).single() > 0;
        if (!"RESET".equals(input.purpose())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择密码重置");
        }
        if (!accountExists) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到该账号");
        }
        String code = UUID.randomUUID().toString();
        LocalDateTime expiresAt = LocalDateTime.now().plusHours(2).withNano(0);
        db.sql("""
                INSERT INTO account_code(fingerprint,username,purpose,issued_by,expires_at) VALUES (?,?,?,?,?)
                """).params(fingerprint(code), username, input.purpose(), admin, expiresAt).update();
        return new IssuedCode(username, input.purpose(), code, expiresAt);
    }

    void consume(String username, String purpose, String code) {
        LocalDateTime now = LocalDateTime.now();
        if (code == null || code.length() > 80 || db.sql("""
                UPDATE account_code SET used_at=? WHERE fingerprint=? AND username=? AND purpose=?
                AND used_at IS NULL AND expires_at>?
                """).params(now, fingerprint(code.strip()), username, purpose, now).update() != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "代码无效、已过期或已使用");
        }
    }

    void lockAccount(String username) {
        db.sql("SELECT username FROM member_profile WHERE username=? FOR UPDATE").param(username)
                .query(String.class).optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到该账号"));
    }

    void ensureAccess(String username) {
        db.sql("""
                INSERT INTO member_access(username)
                SELECT username FROM member_profile WHERE username=?
                AND NOT EXISTS (SELECT 1 FROM member_access WHERE member_access.username=member_profile.username)
                """).param(username).update();
    }

    void verify(String username, boolean admin) {
        ensureAccess(username);
        db.sql("UPDATE member_access SET verified=TRUE, is_admin=? WHERE username=?")
                .params(admin, username).update();
    }

    void expireSessionsAndResetCodes(String username) {
        ensureAccess(username);
        db.sql("UPDATE member_access SET session_version=session_version+1 WHERE username=?").param(username).update();
        db.sql("UPDATE account_code SET used_at=? WHERE username=? AND purpose='RESET' AND used_at IS NULL")
                .params(LocalDateTime.now(), username).update();
    }

    void notify(String username, Long teamId, String title, String content) {
        db.sql("INSERT INTO member_notice(recipient,team_id,title,content) VALUES (?,?,?,?)")
                .param(username).param(teamId).param(title).param(content).update();
    }

    Inbox inbox(String username) {
        List<Notice> notices = db.sql("SELECT * FROM member_notice WHERE recipient=? ORDER BY id DESC LIMIT 100")
                .param(username).query((row, i) -> new Notice(row.getLong("id"), row.getObject("team_id", Long.class),
                        row.getString("title"), row.getString("content"), row.getObject("created_at", LocalDateTime.class),
                        row.getBoolean("seen"))).list();
        return new Inbox(notices, unread(username));
    }

    int unread(String username) {
        return db.sql("SELECT COUNT(*) FROM member_notice WHERE recipient=? AND seen=FALSE")
                .param(username).query(Integer.class).single();
    }

    void markSeen(String username, Long id) {
        if (id == null) {
            db.sql("UPDATE member_notice SET seen=TRUE WHERE recipient=? AND seen=FALSE").param(username).update();
        } else {
            db.sql("UPDATE member_notice SET seen=TRUE WHERE recipient=? AND id=?").params(username, id).update();
        }
    }

    static String username(String value) {
        String result = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
        if (!result.matches("[a-z0-9][a-z0-9_]{2,31}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "账号须为 3–32 位字母、数字或下划线");
        }
        return result;
    }

    private static String fingerprint(String code) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
