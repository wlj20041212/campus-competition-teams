package cn.campus.competition;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

final class Models {
    private Models() {}

    record Profile(String username, String name, String major, String bio, List<String> skills, List<String> slots,
                   boolean verified, boolean admin, String accountType, String email, boolean bindingRequired) {}
    record Credentials(String username, String password) {}
    record Registration(String username, String password, String name, String major, String accountType,
                        String email, String code) {
        Registration(String username, String password, String name, String major, String accountType) {
            this(username, password, name, major, accountType, null, null);
        }
    }
    record EmailRequest(String username, String accountType, String email) {}
    record EmailBinding(String email, String code) {}
    record PasswordReset(String username, String code, String password) {}
    record Login(Profile profile, long version) {}
    record ProfileInput(String name, String major, String bio, List<String> skills, List<String> slots) {}
    record RoleInput(Long id, String name, List<String> skills, int seats) {
        RoleInput(String name, List<String> skills, int seats) {
            this(null, name, skills, seats);
        }
    }
    record TeamInput(String title, String competition, String category, LocalDate deadline,
                     String description, List<String> slots, List<RoleInput> roles) {}
    record Team(long id, String owner, String ownerName, String title, String competition, String category,
                LocalDate deadline, String description, List<String> slots, List<Role> roles, boolean closed, boolean hidden) {}
    record Role(long id, String name, List<String> skills, int seats, int filled) {}
    record Application(long id, String username, String name, String message, List<String> skills,
                       List<String> slots, String status, Long roleId) {}
    record ApplyInput(String message) {}
    record ReviewInput(String action, Long roleId) {}
    record RosterMember(String username, String name, long roleId) {}
    record Detail(Team team, Application myApplication, List<Application> reviewQueue,
                  List<RosterMember> roster, List<String> commonSlots) {}
    record AppliedTeam(Team team, String status) {}
    record Fit(long teamId, boolean saved, String status, List<String> commonSlots,
               List<Long> eligibleRoles, String reason) {}
    record Dashboard(List<Team> owned, List<AppliedTeam> applied) {}
    record Assignment(long applicationId, String name, long roleId, String roleName) {}
    record Match(String slot, List<Assignment> assignments, int arrivalOrderCount, int vacancies) {}
    record Notice(long id, Long teamId, String title, String content, LocalDateTime createdAt, boolean seen) {}
    record Inbox(List<Notice> notices, int unread) {}
    record AccountSummary(String username, String name, String major, boolean verified, boolean admin,
                          boolean suspended, String accountType, String email) {}
    record AdminOverview(List<AccountSummary> accounts, List<Team> recruitments) {}
    record IssueCode(String username, String purpose) {}
    record IssuedCode(String username, String purpose, String code, LocalDateTime expiresAt) {}
    record AccountStatus(Boolean suspended) {}
    record Moderation(Boolean hidden) {}
}
