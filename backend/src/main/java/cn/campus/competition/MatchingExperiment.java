package cn.campus.competition;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Function;

import static cn.campus.competition.Models.*;
import static cn.campus.competition.TeamMatcher.Strategy.*;

/** Paired, synthetic cohorts. No production profiles or applications are read. */
final class MatchingExperiment {
    private MatchingExperiment() {}

    record Config(Integer seed, Integer applicants, Integer samples) {}
    record Candidate(long id, List<String> skills, List<String> slots) {}
    record Outcome(String slot, List<Assignment> assignments, long nanos) {}
    record Sample(int id, List<Candidate> candidates, Outcome arrival, Outcome augmenting) {}
    record Stats(int filled, int fullTeams, double medianNanos) {}
    record Report(Config config, List<Role> roles, List<String> slots, int vacancies,
                  Stats arrival, Stats augmenting, int improved, List<Sample> samples) {}

    private static final List<Role> ROLES = List.of(
            new Role(1, "前端开发", List.of("Vue"), 2, 0),
            new Role(2, "后端开发", List.of("Java"), 2, 0),
            new Role(3, "交互设计", List.of("Figma"), 1, 0),
            new Role(4, "软件测试", List.of("测试"), 1, 0));
    private static final Team TEAM = new Team(0, "simulation", "模拟队长", "模拟招募", "", "",
            LocalDate.MAX, "", List.of("5-2", "6-1", "7-0"), ROLES, false, false);
    private static final int CAPACITY = ROLES.stream().mapToInt(Role::seats).sum();

    static Report run(Config cfg) {
        if (cfg == null || cfg.seed() == null || cfg.seed() < 0 || cfg.seed() > 999999999)
            throw new IllegalArgumentException("随机种子须为 0 至 999999999 的整数");
        if (cfg.applicants() == null || cfg.applicants() < 1 || cfg.applicants() > 30)
            throw new IllegalArgumentException("每组报名人数须为 1 至 30 的整数");
        if (cfg.samples() == null || cfg.samples() < 1 || cfg.samples() > 100)
            throw new IllegalArgumentException("模拟组数须为 1 至 100 的整数");

        Random random = new Random(cfg.seed());
        List<Sample> samples = new ArrayList<>();
        int improved = 0;
        for (int id = 1; id <= cfg.samples(); id++) {
            List<Application> applicants = generate(random, cfg.applicants());
            if (id == 1) {
                for (int i = 0; i < 10; i++) {
                    TeamMatcher.plan(TEAM, applicants, ARRIVAL);
                    TeamMatcher.plan(TEAM, applicants, AUGMENTING);
                }
            }
            // Alternate order to reduce systematic first-call bias.
            boolean baselineFirst = id % 2 == 1;
            Outcome first = time(applicants, baselineFirst ? ARRIVAL : AUGMENTING);
            Outcome second = time(applicants, baselineFirst ? AUGMENTING : ARRIVAL);
            Outcome arrival = baselineFirst ? first : second;
            Outcome augmenting = baselineFirst ? second : first;
            if (augmenting.assignments().size() > arrival.assignments().size()) improved++;
            List<Candidate> candidates = applicants.stream()
                    .map(a -> new Candidate(a.id(), a.skills(), a.slots())).toList();
            samples.add(new Sample(id, candidates, arrival, augmenting));
        }
        return new Report(cfg, ROLES, TEAM.slots(), CAPACITY, summarize(samples, Sample::arrival),
                summarize(samples, Sample::augmenting), improved, samples);
    }

    private static List<Application> generate(Random random, int count) {
        List<Application> applicants = new ArrayList<>(count);
        for (int id = 1; id <= count; id++) {
            // As in the application form, require a relevant skill and a compatible time.
            List<String> skills = new ArrayList<>();
            List<String> slots = new ArrayList<>();
            while (skills.isEmpty()) {
                for (Role role : ROLES) {
                    double probability = role.id() == 3 ? 0.18 : 0.35;
                    if (random.nextDouble() < probability) skills.add(role.skills().get(0));
                }
            }
            while (slots.isEmpty()) {
                for (String slot : TEAM.slots()) {
                    if (random.nextDouble() < 0.55) slots.add(slot);
                }
            }
            applicants.add(new Application(id, "sim" + id, "P" + id, "", skills, slots, "PENDING", null));
        }
        return applicants;
    }

    private static Outcome time(List<Application> applicants, TeamMatcher.Strategy strategy) {
        long start = System.nanoTime();
        TeamMatcher.Plan plan = TeamMatcher.plan(TEAM, applicants, strategy);
        long nanos = System.nanoTime() - start;
        return new Outcome(plan.slot(), plan.assignments(), nanos);
    }

    private static Stats summarize(List<Sample> samples, Function<Sample, Outcome> select) {
        List<Outcome> results = samples.stream().map(select).toList();
        int filled = results.stream().mapToInt(r -> r.assignments().size()).sum();
        int fullTeams = (int) results.stream().filter(r -> r.assignments().size() == CAPACITY).count();
        long[] times = results.stream().mapToLong(Outcome::nanos).sorted().toArray();
        double median = (times[(times.length - 1) / 2] + times[times.length / 2]) / 2.0;
        return new Stats(filled, fullTeams, median);
    }
}
