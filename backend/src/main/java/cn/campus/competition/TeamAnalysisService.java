package cn.campus.competition;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import static cn.campus.competition.Models.*;

@Service
class TeamAnalysisService {
    record Options(boolean local, boolean deepseek, String model) {}
    record Metrics(int vacancies, int pending, int fillable, int overdue, int unfinished,
                   List<String> commonSlots) {}
    record Report(String source, String model, String summary, List<String> risks, List<String> actions,
                  String notice, Metrics metrics, String suggestion) {}
    private static final String DEEPSEEK = "deepseek-flash";
    private final CompetitionService competition;
    private final WorkspaceService workspace;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final Semaphore inference = new Semaphore(1);
    private final String localModel;
    private final boolean allowLocal;
    private final String deepseekKey;
    private final int dailyLimit;
    private LocalDate quotaDay;
    private int used;

    TeamAnalysisService(CompetitionService competition, WorkspaceService workspace, ObjectMapper json,
                        @Value("${campus.ai.local-model:qwen2.5:1.5b}") String localModel,
                        @Value("${campus.ai.local-enabled:true}") boolean allowLocal,
                        @Value("${DEEPSEEK_API_KEY:}") String deepseekKey,
                        @Value("${campus.ai.daily-limit:30}") int dailyLimit) {
        this.competition = competition;
        this.workspace = workspace;
        this.json = json;
        this.localModel = localModel;
        this.allowLocal = allowLocal;
        this.deepseekKey = deepseekKey.strip();
        this.dailyLimit = dailyLimit;
    }

    Options options(long id, String username) {
        workspace.authorize(id, username, false);
        return options();
    }

    Options options() {
        return new Options(allowLocal && localReady(), !deepseekKey.isEmpty(), localModel);
    }

    private boolean localReady() {
        try {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:11434/v1/models"))
                    .timeout(Duration.ofSeconds(2)).GET().build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) return false;
            for (JsonNode model : json.readTree(response.body()).path("data")) {
                if (localModel.equals(model.path("id").asText())) return true;
            }
        } catch (IOException ignored) {
            return false;
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
        return false;
    }

    Report analyze(long id, String username, String mode) {
        Detail detail = workspace.authorize(id, username, false);
        Team team = detail.team();
        LocalDate today = LocalDate.now();
        boolean open = !team.closed() && !team.hidden() && !team.deadline().isBefore(today);
        List<Application> applicants = competition.applications(id);
        int pending = (int) applicants.stream().filter(a -> "PENDING".equals(a.status())).count();
        Match plan = TeamMatcher.recommend(team, applicants);
        var tasks = workspace.tasks(id);
        int unfinished = (int) tasks.stream().filter(t -> !"DONE".equals(t.status())).count();
        int overdue = (int) tasks.stream().filter(t -> !"DONE".equals(t.status()) && t.dueDate().isBefore(today)).count();
        Metrics metrics = new Metrics(plan.vacancies(), pending, open ? plan.assignments().size() : 0,
                overdue, unfinished, detail.commonSlots());
        Report report = readiness(mode, metrics, open, tasks.size(), ChronoUnit.DAYS.between(today, team.deadline()));
        workspace.authorize(id, username, false);
        return report;
    }

    Report demo(String mode) {
        return readiness(mode, new Metrics(3, 2, 2, 1, 3, List.of("6-1")), true, 5, 6);
    }

    private Report readiness(String mode, Metrics m, boolean open, int totalTasks, long days) {
        List<String> risks = new ArrayList<>();
        List<String> actions = new ArrayList<>();
        if (m.overdue() > 0) {
            risks.add("有 " + m.overdue() + " 项任务已逾期。");
            actions.add("先确认逾期任务的阻塞原因，再调整负责人和期限。");
        }
        if (!open && m.vacancies() > 0) {
            risks.add("招募已停止，仍有 " + m.vacancies() + " 个岗位空缺。");
            actions.add("核对现有分工，把未覆盖的工作拆成任务。");
        } else if (m.vacancies() > m.fillable()) {
            risks.add("现有申请最多能补齐 " + m.fillable() + " 个名额，仍缺 " + (m.vacancies() - m.fillable()) + " 人。");
            actions.add("检查缺人岗位的技能要求和协作时间，补充招募说明。");
        }
        if (m.fillable() > 0) actions.add("核对推荐岗位与共同空闲时间，再由队长确认录取。");
        if (open && days <= 3 && m.vacancies() > 0) risks.add("招募即将截止，请尽快核对申请。");
        if (m.commonSlots().size() <= 1) {
            risks.add("全队共同空闲时段较少，临时改期可能影响协作。");
            actions.add("提前约定备用沟通方式，并在备赛空间记录分工。");
        }
        if (totalTasks == 0) actions.add("建立首个备赛里程碑，明确负责人和完成日期。");
        else if (m.unfinished() == 0) actions.add("安排一次模拟答辩，检查作品演示、材料和分工。");
        else if (m.overdue() == 0) actions.add("优先跟进最早到期的未完成任务。");
        if (risks.isEmpty()) risks.add("暂无明显的岗位或进度风险。");
        String summary = "现有 " + m.vacancies() + " 个空缺，" + m.pending() + " 份待审申请，" + m.unfinished() + " 项未完成任务。";
        var facts = Map.of("招募中", open, "距招募截止天数", days, "岗位空缺", m.vacancies(), "待审申请", m.pending(),
                "可补人数", m.fillable(), "共同时间段数", m.commonSlots().size(), "任务总数", totalTasks,
                "未完成任务", m.unfinished(), "逾期任务", m.overdue());
        return report(mode, summary, risks, actions, m, facts, "解释如何落实这项建议：" + actions.get(0));
    }

    Report experiment(String mode, MatchingExperiment.Report data) {
        int gain = data.augmenting().filled() - data.arrival().filled();
        int extraTeams = data.augmenting().fullTeams() - data.arrival().fullTeams();
        String summary = gain == 0 ? "本次两种算法的岗位填补数相同。" :
                "增广路在 " + data.improved() + " 组中多填了 " + gain + " 个岗位，满编队伍增加 " + extraTeams + " 支。";
        var facts = Map.of("每组报名人数", data.config().applicants(), "模拟组数", data.config().samples(),
                "每组名额", data.vacancies(), "顺序贪心填补", data.arrival().filled(),
                "增广路填补", data.augmenting().filled(), "改善组数", data.improved());
        String focus = gain > 0 ? "从多技能候选人换岗角度说明增广路为何可能补齐更多岗位" :
                "解释两种算法为何可能得到相同填补数，避免断言具体原因";
        return report(mode, summary, List.of("模拟结果只适用于当前参数，无法直接推断真实报名效果。"),
                List.of("改变报名人数，保持随机种子和组数一致，比较岗位填补率。"), null, facts, focus);
    }

    private Report report(String mode, String summary, List<String> risks, List<String> actions, Metrics metrics,
                          Map<String, ?> facts, String focus) {
        Report fallback = new Report("rules", "", summary, risks, actions, "", metrics, "");
        if ("rules".equals(mode)) return fallback;
        boolean local = "local".equals(mode);
        if (local ? !allowLocal : deepseekKey.isEmpty()) return fallback(fallback, "所选模型未配置。");
        if (!inference.tryAcquire()) return fallback(fallback, "模型正在处理其他请求。");
        try {
            if (!local && !reserveCall()) return fallback(fallback, "今日模型请求已达本服务上限。");
            String model = local ? localModel : DEEPSEEK;
            String suggestion = generate(local, model, facts, focus);
            return new Report(mode, model, summary, risks, actions, "", metrics, suggestion);
        } catch (IOException failed) {
            return fallback(fallback, "模型暂时不可用或回复格式异常。");
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return fallback(fallback, "分析已中断。");
        } finally {
            inference.release();
        }
    }

    // Only one inference may run at a time. This counter is local to the current process.
    private boolean reserveCall() {
        LocalDate today = LocalDate.now();
        if (!today.equals(quotaDay)) {
            quotaDay = today;
            used = 0;
        }
        if (used >= dailyLimit) return false;
        used++;
        return true;
    }

    private Report fallback(Report base, String notice) {
        return new Report("rules", "", base.summary(), base.risks(), base.actions(), notice, base.metrics(), "");
    }

    private String generate(boolean local, String model, Map<String, ?> facts, String focus) throws IOException, InterruptedException {
        String url = local ? "http://127.0.0.1:11434/v1/chat/completions" : "https://api.deepseek.com/chat/completions";
        // Only computed numbers and fixed descriptions reach the provider.
        var messages = List.of(
                Map.of("role", "system", "content", "你是校园竞赛备赛助理。用简体中文给出具体做法或解释，"
                        + "不复述数字，不涉及个人评判或录取决定，直接用纯文本说明，限制在" + (local ? "60" : "180") + "字以内。"),
                Map.of("role", "user", "content", focus + "。背景统计：" + json.writeValueAsString(facts)));
        Map<String, Object> body = new HashMap<>();
        body.put("model", model);
        body.put("messages", messages);
        body.put("stream", false);
        body.put("max_tokens", local ? 100 : 350);
        body.put("temperature", 0.15);
        var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(45))
                .header("Content-Type", "application/json");
        if (!local) {
            body.put("thinking", Map.of("type", "disabled"));
            request.header("Authorization", "Bearer " + deepseekKey);
        }
        request.POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IOException("Model unavailable");
        String text = json.readTree(response.body()).path("choices").path(0).path("message").path("content").asText("").strip();
        if (text.isBlank() || text.length() > 500 || text.matches("(?s).*[0-9０-９*#].*")
                || text.contains("面试") || text.contains("录取")) {
            throw new IOException("Invalid response");
        }
        return text;
    }
}
