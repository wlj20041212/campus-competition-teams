package cn.campus.competition;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static cn.campus.competition.Models.*;

final class TeamMatcher {
    private TeamMatcher() {}

    enum Strategy { ARRIVAL, AUGMENTING }
    record Plan(String slot, List<Assignment> assignments, int vacancies) {}

    static Match recommend(Team team, List<Application> applications) {
        Plan best = plan(team, applications, Strategy.AUGMENTING);
        Plan baseline = plan(team, applications, Strategy.ARRIVAL);
        return new Match(best.slot(), best.assignments(), baseline.assignments().size(), best.vacancies());
    }

    // Benchmark each strategy separately, using the same real-world eligibility rules.
    static Plan plan(Team team, List<Application> applications, Strategy strategy) {
        List<Role> vacancySlots = new ArrayList<>();
        for (Role role : team.roles()) {
            for (int i = role.filled(); i < role.seats(); i++) {
                vacancySlots.add(role);
            }
        }

        List<String> rosterSlots = new ArrayList<>(team.slots());
        List<Application> pending = applications.stream().filter(a -> a.status().equals("PENDING")).toList();
        applications.stream().filter(a -> a.status().equals("APPROVED"))
                .forEach(a -> rosterSlots.retainAll(a.slots()));

        Plan best = new Plan(null, List.of(), vacancySlots.size());
        for (String slot : rosterSlots) {
            List<Application> available = pending.stream().filter(a -> a.slots().contains(slot)).toList();
            List<Assignment> assignments = assign(available, vacancySlots, strategy);
            if (best.slot() == null || assignments.size() > best.assignments().size()) {
                best = new Plan(slot, assignments, vacancySlots.size());
            }
        }
        return best;
    }

    static boolean qualifies(Application application, Role role) {
        return role.skills().stream().allMatch(required ->
                application.skills().stream().anyMatch(skill -> skill.equalsIgnoreCase(required)));
    }

    private static List<Assignment> assign(List<Application> applicants, List<Role> vacancySlots, Strategy strategy) {
        Application[] occupants = new Application[vacancySlots.size()];
        int filled = 0;
        for (Application applicant : applicants) {
            if (filled == occupants.length) break;
            if (takeFreeSeat(applicant, vacancySlots, occupants)
                    || (strategy == Strategy.AUGMENTING && reassign(applicant, vacancySlots, occupants, new HashSet<>()))) {
                filled++;
            }
        }
        List<Assignment> result = new ArrayList<>();
        for (int i = 0; i < occupants.length; i++) {
            Application applicant = occupants[i];
            Role role = vacancySlots.get(i);
            if (applicant != null) {
                result.add(new Assignment(applicant.id(), applicant.name(), role.id(), role.name()));
            }
        }
        return result;
    }

    private static boolean takeFreeSeat(Application applicant, List<Role> vacancySlots, Application[] occupants) {
        for (int i = 0; i < occupants.length; i++) {
            if (occupants[i] == null && qualifies(applicant, vacancySlots.get(i))) {
                occupants[i] = applicant;
                return true;
            }
        }
        return false;
    }

    // Only move an earlier applicant if that person can be placed elsewhere.
    private static boolean reassign(Application applicant, List<Role> vacancySlots,
                                    Application[] occupants, Set<Integer> visited) {
        for (int i = 0; i < occupants.length; i++) {
            if (occupants[i] != null && qualifies(applicant, vacancySlots.get(i)) && visited.add(i)
                    && (takeFreeSeat(occupants[i], vacancySlots, occupants)
                    || reassign(occupants[i], vacancySlots, occupants, visited))) {
                occupants[i] = applicant;
                return true;
            }
        }
        return false;
    }
}
