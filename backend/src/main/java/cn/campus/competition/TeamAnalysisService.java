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
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import static cn.campus.competition.Models.*;

@Service
class TeamAnalysisService {
    record Options(boolean local, boolean agnes, String model) {}
    record Metrics(int vacancies, int pending, int fillable, int overdue, int unfinished,
                   List<String> commonSlots) {}
    record Report(String source, String model, String summary, List<String> risks, List<String> actions,
                  String notice, Metrics metrics) {}

    private final CompetitionService competition;
    private final WorkspaceService workspace;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final Semaphore inference = new Semaphore(1);
    private final String localModel;
    private final boolean allowAgnes;
    private final boolean allowLocal;
    private final String agnesKey;

    TeamAnalysisService(CompetitionService competition, WorkspaceService workspace, ObjectMapper json,
                        @Value("${campus.ai.local-model:qwen2.5:1.5b}") String localModel,
                        @Value("${campus.ai.agnes-key:}") String agnesKey,
                        @Value("${campus.ai.agnes-enabled:true}") boolean allowAgnes,
                        @Value("${campus.ai.local-enabled:true}") boolean allowLocal) {
        this.competition = competition;
        this.workspace = workspace;
        this.json = json;
        this.localModel = localModel;
        this.agnesKey = agnesKey;
        this.allowAgnes = allowAgnes;
        this.allowLocal = allowLocal;
    }

    Options options(long id, String username) {
        workspace.authorize(id, username, false);
        return new Options(allowLocal && localReady(), allowAgnes, localModel);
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
        List<String> risks = new ArrayList<>();
        List<String> actions = new ArrayList<>();
        if (!open && metrics.vacancies() > 0) {
            risks.add("当前招募已停止，仍有 " + metrics.vacancies() + " 个岗位空缺。");
            actions.add("队长可核对现有分工，把未覆盖的工作拆成任务。");
        } else if (metrics.vacancies() > metrics.fillable()) {
            risks.add("当前申请最多能补齐 " + metrics.fillable() + " 个名额，仍缺 " +
                    (metrics.vacancies() - metrics.fillable()) + " 人。");
            actions.add("检查缺人岗位的技能要求和协作时间，补充招募说明。");
        }
        if (metrics.fillable() > 0) {
            actions.add("队长可在申请管理中核对推荐岗位与共同时间，再确认录取。");
        }
        if (metrics.commonSlots().size() <= 1) {
            risks.add("队伍可共同参加的时段较少，临时改期可能影响协作。");
            actions.add("提前约定备用沟通方式，并在备赛空间记录分工。");
        }
        if (overdue > 0) {
            risks.add("有 " + overdue + " 项任务已逾期。");
            actions.add("先确认逾期任务的阻塞原因，再调整负责人和期限。");
        } else if (tasks.isEmpty()) {
            actions.add("在备赛空间建立首个里程碑，明确负责人和完成日期。");
        } else if (unfinished > 0) {
            actions.add("按截止日期检查未完成任务，优先处理最早到期的一项。");
        } else {
            actions.add("安排一次模拟答辩，检查作品演示、材料和分工。");
        }
        if (risks.isEmpty()) risks.add("暂无明显的岗位或进度风险。");
        String summary = "现有 " + metrics.vacancies() + " 个空缺，" + pending + " 份待审申请，" +
                unfinished + " 项未完成任务。";
        if ("rules".equals(mode)) return rules(summary, risks, actions, "", metrics);
        if ("local".equals(mode) && !allowLocal || "agnes".equals(mode) && !allowAgnes) {
            return rules(summary, risks, actions, "此环境未启用所选模型。", metrics);
        }
        if (!inference.tryAcquire()) return rules(summary, risks, actions, "模型正在处理其他请求。", metrics);
        try {
            // Only fixed labels and numeric aggregates are sent. Never send names, messages or free-form text.
            var facts = Map.of("招募中", open, "距招募截止天数", ChronoUnit.DAYS.between(today, team.deadline()),
                    "岗位空缺", metrics.vacancies(), "待审申请", pending, "可补人数", metrics.fillable(),
                    "共同时间段数", metrics.commonSlots().size(), "任务总数", tasks.size(),
                    "未完成任务", unfinished, "逾期任务", overdue);
            String model = "local".equals(mode) ? localModel : "agnes-3.0-flash";
            String focus = overdue > 0 ? "排查逾期任务的阻塞原因" :
                    metrics.fillable() > 0 ? "核对待审申请的推荐岗位和共同空闲时间" :
                    metrics.vacancies() > 0 && open ? "补充岗位招募说明" :
                    tasks.isEmpty() ? "确定备赛的首个里程碑" :
                    unfinished > 0 ? "跟进最早到期的任务" : "组织一次模拟答辩";
            String suggestion = generate(mode, model, facts, focus);
            workspace.authorize(id, username, false);
            return new Report(mode, model, suggestion, risks, actions, "", metrics);
        } catch (RateLimited limited) {
            return rules(summary, risks, actions, "模型请求受限，请稍后重试。当前显示规则分析。", metrics);
        } catch (IOException | IllegalArgumentException failed) {
            return rules(summary, risks, actions, "模型暂时不可用，已根据当前数据生成规则分析。", metrics);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            return rules(summary, risks, actions, "分析已中断，已显示规则分析。", metrics);
        } finally {
            inference.release();
        }
    }

    private Report rules(String summary, List<String> risks, List<String> actions, String notice, Metrics metrics) {
        return new Report("rules", "", summary, risks, actions, notice, metrics);
    }

    private static class RateLimited extends IOException {}

    private String generate(String mode, String model, Map<String, ?> facts, String focus) throws IOException, InterruptedException {
        boolean local = "local".equals(mode);
        String url = local ? "http://127.0.0.1:11434/v1/chat/completions" :
                agnesKey.isBlank() ? "https://ai.wanglejiang.top" : "https://api.agnes-ai.cn/v1/chat/completions";
        var messages = List.of(
                Map.of("role", "system", "content", "你是校园竞赛备赛助理。只说如何做好给定行动，面向队长写一句具体的中文建议。"
                        + "不要涉及人数、录取决定或面试，不要改动已有安排。限60字，不要使用 Markdown。"),
                Map.of("role", "user", "content", "请解释如何" + focus + "。背景统计：" + json.writeValueAsString(facts)));
        var body = Map.of("model", model, "messages", messages, "stream", false, "max_tokens", 100, "temperature", 0.15);
        var request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(45))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        if (!local && !agnesKey.isBlank()) request.header("Authorization", "Bearer " + agnesKey);
        var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 429) throw new RateLimited();
        if (response.statusCode() != 200) throw new IOException("Model unavailable");
        String text = json.readTree(response.body()).path("choices").path(0).path("message").path("content").asText("").strip();
        if (text.isBlank() || text.length() > 160 || text.matches("(?s).*[0-9０-９*#].*")
                || text.contains("面试") || text.contains("录取") || text.contains("人数")) {
            throw new IOException("Invalid response");
        }
        return text;
    }
}
