package cn.campus.competition;

import jakarta.annotation.PostConstruct;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static cn.campus.competition.Models.*;

@Service
@DependsOnDatabaseInitialization
class EmailVerificationService {
    private static final Pattern EMAIL = Pattern.compile(
            "[a-z0-9_+%-]+(?:\\.[a-z0-9_+%-]+)*@[a-z0-9](?:[a-z0-9-]*[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]*[a-z0-9])?)+");
    private final DataSource dataSource;
    private final JdbcClient db;
    private final PortalService portal;
    private final VerificationMailer mailer;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Challenge> challenges = new HashMap<>();
    private final Map<String, Instant> cooldowns = new HashMap<>();
    private final Map<String, Window> limits = new HashMap<>();

    private record Challenge(String username, String purpose, String code, Instant expires, int attempts) {}
    private record Window(Instant expires, int count) {}

    EmailVerificationService(DataSource dataSource, JdbcClient db, PortalService portal, VerificationMailer mailer) {
        this.dataSource = dataSource;
        this.db = db;
        this.portal = portal;
        this.mailer = mailer;
    }

    @PostConstruct
    void migrate() {
        // Existing MySQL installations can run with regular schema initialization disabled.
        new ResourceDatabasePopulator(new ClassPathResource("identity.sql")).execute(dataSource);
    }

    static String account(String value, String type) {
        String username = PortalService.username(value);
        if ("STUDENT".equals(type) && username.matches("[0-9]{4,32}")) return username;
        if ("TEACHER".equals(type) && username.matches("[a-z0-9]{3,32}")) return username;
        throw bad("学生学号须为 4–32 位数字，教师工号须为 3–32 位字母或数字");
    }

    private static String email(String input) {
        String value = input == null ? "" : input.strip().toLowerCase(Locale.ROOT);
        if (value.length() > 254 || value.indexOf('@') > 64 || !EMAIL.matcher(value).matches()) {
            throw bad("请填写有效的邮箱地址");
        }
        return value;
    }

    String requestRegistration(EmailRequest input, String ip) {
        String username = account(input.username(), input.accountType());
        if (db.sql("SELECT COUNT(*) FROM member_profile WHERE username=?").param(username).query(Integer.class).single() > 0) {
            throw conflict("该账号已注册，请登录");
        }
        return send(username, input.accountType(), email(input.email()), ip);
    }

    String requestBinding(String username, String address, String ip) {
        return send(username, bindingPurpose(username), email(address), ip);
    }

    private String bindingPurpose(String username) {
        var access = portal.access(username);
        if (access.admin() || !access.bindingRequired()) throw conflict("已绑定邮箱请联系管理员解绑");
        return "BIND:" + access.version();
    }

    private String send(String username, String purpose, String address, String ip) {
        if (db.sql("SELECT COUNT(*) FROM member_identity WHERE email=?").param(address).query(Integer.class).single() > 0) {
            throw conflict("邮箱已被绑定，请联系管理员解绑");
        }
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        Instant now = Instant.now();
        Challenge challenge = new Challenge(username, purpose, code, now.plusSeconds(300), 0);
        synchronized (this) {
            cooldowns.values().removeIf(until -> !until.isAfter(now));
            limits.values().removeIf(window -> !window.expires().isAfter(now));
            challenges.values().removeIf(item -> !item.expires().isAfter(now));
            if (!mailer.testMode && (cooldowns.containsKey(address) || cooldowns.containsKey(username))) throw tooMany();
            limit("ip:" + ip, now, 20);
            limit("email:" + address, now, 5);
            limit("account:" + username, now, 5);
            limit("service", now, 100);
            cooldowns.put(address, now.plusSeconds(60));
            cooldowns.put(username, now.plusSeconds(60));
            challenges.put(address, challenge);
        }
        try {
            mailer.send(address, code);
        } catch (ResponseStatusException failed) {
            synchronized (this) {
                challenges.remove(address, challenge);
            }
            throw failed;
        }
        return mailer.testMode ? code : null;
    }

    private void limit(String key, Instant now, int max) {
        Window window = limits.getOrDefault(key, new Window(now.plusSeconds(3600), 0));
        if (window.count() >= max) throw tooMany();
        limits.put(key, new Window(window.expires(), window.count() + 1));
    }

    synchronized String verify(String username, String purpose, String input, String code) {
        String address = email(input);
        Challenge challenge = challenges.get(address);
        if (challenge != null && challenge.expires().isAfter(Instant.now())
                && challenge.username().equals(username) && challenge.purpose().equals(purpose)) {
            if (Objects.equals(challenge.code(), code)) {
                challenges.remove(address);
                return address;
            }
            if (challenge.attempts() >= 4) challenges.remove(address);
            else challenges.put(address, new Challenge(username, purpose, challenge.code(),
                    challenge.expires(), challenge.attempts() + 1));
        }
        throw bad("验证码错误、已过期或已使用，请核对后重试");
    }

    void save(String username, String type, String address) {
        try {
            int changed = db.sql("UPDATE member_identity SET email=? WHERE username=? AND email IS NULL")
                    .params(address, username).update();
            if (changed == 0) {
                db.sql("INSERT INTO member_identity(username,account_type,email) VALUES (?,?,?)")
                        .params(username, type, address).update();
            }
            portal.ensureAccess(username);
        } catch (DuplicateKeyException duplicate) {
            throw conflict("邮箱已被绑定，请联系管理员解绑");
        }
    }

    @Transactional
    public void bind(String username, EmailBinding input) {
        portal.lockAccount(username);
        String address = verify(username, bindingPurpose(username), input.email(), input.code());
        save(username, "LEGACY", address);
    }

    @Transactional
    public void unbind(String admin, String username) {
        portal.requireAdmin(admin);
        portal.lockAccount(username);
        if (portal.access(username).admin()) throw bad("不能在此处解绑管理员账号");
        if (db.sql("UPDATE member_identity SET email=NULL WHERE username=? AND email IS NOT NULL")
                .param(username).update() == 0) throw conflict("该账号没有绑定邮箱");
        portal.expireSessionsAndResetCodes(username);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private static ResponseStatusException tooMany() {
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁，请稍后再试");
    }
}
