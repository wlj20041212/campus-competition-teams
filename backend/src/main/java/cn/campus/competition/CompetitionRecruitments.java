package cn.campus.competition;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import static cn.campus.competition.Models.*;

@Component
@ConditionalOnProperty(name = "campus.recruitments.enabled", havingValue = "true")
class CompetitionRecruitments implements ApplicationRunner {
    private final JdbcClient db;
    private final CompetitionService competition;

    CompetitionRecruitments(JdbcClient db, CompetitionService competition) {
        this.db = db;
        this.competition = competition;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        var owner = db.sql("""
                SELECT username FROM member_access WHERE is_admin=TRUE AND suspended=FALSE
                ORDER BY username LIMIT 1 FOR UPDATE
                """).query(String.class).optional();
        if (owner.isEmpty()) return;

        var slots = new ArrayList<String>();
        for (int day = 1; day <= 7; day++) {
            for (int period = 0; period < 3; period++) slots.add(day + "-" + period);
        }
        LocalDate deadline = LocalDate.now().plusDays(30);
        publish("modeling", owner.get(), new TeamInput(
                "数学建模组队", "全国大学生数学建模竞赛", "数据分析", deadline,
                "招募队友一起练习历年赛题。建模同学负责提炼问题和假设，编程同学负责求解和验证，大家共同撰写论文。",
                slots, List.of(new RoleInput("数学建模", List.of("数学建模"), 1),
                        new RoleInput("编程求解", List.of("Python"), 1))));
        publish("gansu-data", owner.get(), new TeamInput(
                "甘肃省数据挖掘赛组队", "甘肃省大学生数据挖掘与智慧气象人工智能编程挑战赛", "人工智能", deadline,
                "围绕智慧气象方向开展备赛，先整理公开气象数据，再尝试特征提取、模型训练和预测结果评估。",
                slots, List.of(new RoleInput("数据处理", List.of("数据分析"), 1),
                        new RoleInput("模型训练", List.of("Python"), 1))));
        publish("ecommerce", owner.get(), new TeamInput(
                "三创赛组队", "全国大学生电子商务“创新、创意及创业”挑战赛", "创新创业", deadline,
                "围绕校园电商需求做用户访谈，设计产品原型，验证商业模式并准备路演材料。欢迎有调研或产品设计经验的同学。",
                slots, List.of(new RoleInput("用户调研", List.of("用户调研"), 1),
                        new RoleInput("产品原型", List.of("Figma"), 1))));
    }

    private void publish(String key, String owner, TeamInput input) {
        // Keep the original recruitment even after the captain edits it or an admin hides it.
        if (db.sql("SELECT COUNT(*) FROM initial_recruitment WHERE event_key=?")
                .param(key).query(Integer.class).single() > 0) return;
        Team team = competition.create(owner, input);
        db.sql("INSERT INTO initial_recruitment(event_key,team_id) VALUES (?,?)")
                .params(key, team.id()).update();
    }
}
