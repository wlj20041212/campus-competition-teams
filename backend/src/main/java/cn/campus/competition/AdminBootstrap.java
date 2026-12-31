package cn.campus.competition;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import static cn.campus.competition.Models.Registration;

@Component
@Order(0)
class AdminBootstrap implements ApplicationRunner {
    private final String username;
    private final String password;
    private final JdbcClient db;
    private final CompetitionService competition;
    private final PortalService portal;

    AdminBootstrap(@Value("${campus.bootstrap.username:}") String username,
                   @Value("${campus.bootstrap.password:}") String password,
                   JdbcClient db, CompetitionService competition, PortalService portal) {
        this.username = username;
        this.password = password;
        this.db = db;
        this.competition = competition;
        this.portal = portal;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        if (username.isBlank()) return;
        String account = PortalService.username(username);
        if (db.sql("SELECT COUNT(*) FROM member_profile WHERE username=?").param(account).query(Integer.class).single() > 0) {
            if (!portal.access(account).admin()) {
                throw new IllegalStateException("管理员初始账号已被普通用户使用，请更换 CAMPUS_BOOTSTRAP_USERNAME");
            }
            return;
        }
        competition.createAccount(new Registration(account, password, "平台管理员", "", null));
        portal.verify(account, true);
    }
}
