package cn.campus.competition;

import java.time.LocalDate;
import java.util.List;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import static cn.campus.competition.Models.*;

@Component
@ConditionalOnProperty(name = "campus.demo.enabled", havingValue = "true")
class DemoData implements ApplicationRunner {
    private final CompetitionService service;
    private final JdbcClient db;
    private final PortalService portal;

    DemoData(CompetitionService service, JdbcClient db, PortalService portal) {
        this.service = service;
        this.db = db;
        this.portal = portal;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        if (db.sql("SELECT COUNT(*) FROM member_profile WHERE username='demo_admin'").query(Integer.class).single() == 0) {
            service.createAccount(new Registration("demo_admin", "CampusDemo2026", "平台管理员", "", null));
            portal.verify("demo_admin", true);
        }
        if (db.sql("SELECT COUNT(*) FROM member_profile WHERE username='demo_captain'").query(Integer.class).single() > 0) {
            for (String username : List.of("demo_captain", "demo_design", "demo_vue", "demo_data", "demo_video", "demo_product")) {
                if (!portal.access(username).verified()
                        && db.sql("SELECT COUNT(*) FROM member_profile WHERE username=?").param(username).query(Integer.class).single() > 0) {
                    portal.verify(username, false);
                }
            }
            return;
        }
        List<String> evenings = List.of("3-2", "6-1");
        add("demo_captain", "林知行", "软件工程", "负责项目统筹和后端开发。", List.of("Java", "Spring Boot"), evenings);
        add("demo_design", "顾清禾", "数字媒体", "熟悉交互设计，也能用 Vue 实现原型。", List.of("Vue", "Figma"), evenings);
        add("demo_vue", "陈亦安", "计算机科学", "擅长 Vue 组件开发与响应式布局。", List.of("Vue"), List.of("6-1"));
        add("demo_data", "程思远", "数据科学", "想参与一个真实的数据分析项目。", List.of("Python", "数据分析"), evenings);
        add("demo_video", "许青岚", "视觉传达", "负责品牌视觉、动效和展示材料。", List.of("Figma", "视频剪辑"), evenings);
        add("demo_product", "周沐阳", "信息管理", "关注用户调研与产品策划。", List.of("用户调研", "文案"), evenings);

        service.create("demo_product", new TeamInput("旧物循环计划", "大学生创新创业竞赛", "创新创业",
                LocalDate.now().plusDays(29), "从校园闲置物品入手，调研共享与流转场景，制作可演示的创业项目原型。",
                evenings, List.of(new RoleInput("视觉设计", List.of("Figma"), 1))));
        service.create("demo_data", new TeamInput("校园用电数据观察", "大学生数据分析竞赛", "数据分析",
                LocalDate.now().plusDays(24), "用可视化呈现教学楼与宿舍的用电差异，招募一位数据建模同学。",
                evenings, List.of(new RoleInput("数据建模", List.of("Python"), 1))));
        service.create("demo_video", new TeamInput("校园记忆交互展", "数字媒体创意设计竞赛", "视觉设计",
                LocalDate.now().plusDays(27), "将校园影像和口述故事整理成网页交互展览，需要一位前端同学。",
                evenings, List.of(new RoleInput("前端开发", List.of("Vue"), 1))));
        service.create("demo_data", new TeamInput("课堂知识问答助手", "大学生人工智能应用挑战", "人工智能",
                LocalDate.now().plusDays(18), "面向课程资料制作问答原型，招募一位负责数据整理和评测的同学。",
                evenings, List.of(new RoleInput("应用开发", List.of("Python"), 1))));
        Team team = service.create("demo_captain", new TeamInput("青禾协作平台", "大学生计算机设计大赛", "软件开发",
                LocalDate.now().plusDays(21), "准备选报软件应用与开发方向。后端方案已确定，现招募前端开发与交互设计伙伴，"
                + "共同完成需求分析、设计和答辩演示。", evenings,
                List.of(new RoleInput("前端开发", List.of("Vue"), 1), new RoleInput("交互设计", List.of("Figma"), 1))));
        service.apply(team.id(), "demo_design", new ApplyInput("可负责交互设计和 Vue 原型，周三晚上与周六下午有空。"));
        service.apply(team.id(), "demo_vue", new ApplyInput("希望承担前端开发，周六下午可以参加周会。"));
    }

    private void add(String username, String name, String major, String bio, List<String> skills, List<String> slots) {
        service.createAccount(new Registration(username, "CampusDemo2026", name, major, null));
        portal.verify(username, false);
        service.updateProfile(username, new ProfileInput(name, major, bio, skills, slots));
    }
}
