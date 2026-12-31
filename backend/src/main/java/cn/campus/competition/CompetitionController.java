package cn.campus.competition;

import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static cn.campus.competition.Models.*;

@RestController
@RequestMapping("/api")
class CompetitionController {
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;
    private final CompetitionService service;
    private final PortalService portal;
    private final EmailVerificationService email;

    CompetitionController(CompetitionService service, PortalService portal, EmailVerificationService email) {
        this.service = service;
        this.portal = portal;
        this.email = email;
    }

    @GetMapping("/session")
    Profile session(HttpServletRequest request) {
        return service.profile(requireSession(request));
    }

    @PostMapping(path = "/session", consumes = JSON)
    Profile login(@RequestBody Credentials credentials, HttpServletRequest request) {
        return signIn(service.login(credentials), request);
    }

    @PostMapping(path = "/session/logout", consumes = JSON)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    @PostMapping(path = "/members", consumes = JSON)
    @ResponseStatus(HttpStatus.CREATED)
    Profile register(@RequestBody Registration registration, HttpServletRequest request) {
        return signIn(new Login(service.register(registration), 0), request);
    }

    @PostMapping(path = "/email-code", consumes = JSON)
    ResponseEntity<?> registrationCode(@RequestBody EmailRequest input, HttpServletRequest request) {
        return codeResponse(email.requestRegistration(input, request.getRemoteAddr()));
    }

    @PostMapping(path = "/profile/email-code", consumes = JSON)
    ResponseEntity<?> bindingCode(@RequestBody EmailRequest input, HttpServletRequest request) {
        return codeResponse(email.requestBinding(requireSession(request), input.email(), request.getRemoteAddr()));
    }

    private static ResponseEntity<?> codeResponse(String testCode) {
        return testCode == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(Map.of("testCode", testCode));
    }

    @PutMapping(path = "/profile/email", consumes = JSON)
    Profile bind(@RequestBody EmailBinding input, HttpServletRequest request) {
        String username = requireSession(request);
        email.bind(username, input);
        return service.profile(username);
    }

    @DeleteMapping("/admin/accounts/{username}/email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unbind(@PathVariable String username, HttpServletRequest request) {
        email.unbind(requireUser(request), username);
    }

    @PostMapping(path = "/session/reset", consumes = JSON)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reset(@RequestBody PasswordReset input) {
        service.reset(input);
    }

    @GetMapping("/members")
    List<Profile> members() {
        return service.members();
    }

    @GetMapping("/members/{username}")
    Profile profile(@PathVariable String username) {
        return service.publicProfile(username);
    }

    @PutMapping(path = "/profile", consumes = JSON)
    Profile updateProfile(@RequestBody ProfileInput input, HttpServletRequest request) {
        return service.updateProfile(requireUser(request), input);
    }

    @GetMapping("/teams")
    List<Team> teams() {
        return service.teams();
    }

    @GetMapping("/discovery")
    List<Fit> discovery(HttpServletRequest request) {
        return service.discovery(requireUser(request));
    }

    @PutMapping(path = "/teams/{id}/favorite", consumes = JSON)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void favorite(@PathVariable long id, @RequestBody Map<String, Boolean> input, HttpServletRequest request) {
        if (input.get("saved") == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择收藏状态");
        }
        service.favorite(id, requireUser(request), input.get("saved"));
    }

    @GetMapping("/teams/{id}")
    Detail detail(@PathVariable long id, HttpServletRequest request) {
        return service.detail(id, user(request, false));
    }

    @PostMapping(path = "/teams", consumes = JSON)
    @ResponseStatus(HttpStatus.CREATED)
    Team create(@RequestBody TeamInput input, HttpServletRequest request) {
        return service.create(requireUser(request), input);
    }

    @PutMapping(path = "/teams/{id}", consumes = JSON)
    Team update(@PathVariable long id, @RequestBody TeamInput input, HttpServletRequest request) {
        return service.update(id, requireUser(request), input);
    }

    @PostMapping(path = "/teams/{id}/close", consumes = JSON)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void close(@PathVariable long id, HttpServletRequest request) {
        service.close(id, requireUser(request));
    }

    @PostMapping(path = "/teams/{id}/applications", consumes = JSON)
    @ResponseStatus(HttpStatus.CREATED)
    Application apply(@PathVariable long id, @RequestBody ApplyInput input, HttpServletRequest request) {
        return service.apply(id, requireUser(request), input);
    }

    @PostMapping(path = "/teams/{id}/applications/me/{action:withdraw|leave}", consumes = JSON)
    Application cancel(@PathVariable long id, @PathVariable String action, HttpServletRequest request) {
        return service.cancelApplication(id, requireUser(request), action.equals("leave"));
    }

    @PostMapping(path = "/teams/{id}/applications/{applicationId}", consumes = JSON)
    Application review(@PathVariable long id, @PathVariable long applicationId,
                       @RequestBody ReviewInput input, HttpServletRequest request) {
        return service.review(id, applicationId, requireUser(request), input);
    }

    @GetMapping("/teams/{id}/match")
    Match match(@PathVariable long id, HttpServletRequest request) {
        return service.match(id, requireUser(request));
    }

    @PostMapping(path = "/teams/{id}/match/approve", consumes = JSON)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void approvePlan(@PathVariable long id, @RequestBody Match proposal, HttpServletRequest request) {
        service.approvePlan(id, requireUser(request), proposal);
    }

    @GetMapping("/mine")
    Dashboard mine(HttpServletRequest request) {
        return service.dashboard(requireUser(request));
    }

    @GetMapping("/notifications")
    Inbox inbox(HttpServletRequest request) {
        return portal.inbox(requireUser(request));
    }

    @GetMapping("/notifications/unread")
    Map<String, Integer> unread(HttpServletRequest request) {
        return Map.of("unread", portal.unread(requireUser(request)));
    }

    @PostMapping(path = "/notifications/{id}/read", consumes = JSON)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(@PathVariable long id, HttpServletRequest request) {
        portal.markSeen(requireUser(request), id);
    }

    @PostMapping(path = "/notifications/read-all", consumes = JSON)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void readAll(HttpServletRequest request) {
        portal.markSeen(requireUser(request), null);
    }

    @GetMapping("/admin")
    AdminOverview admin(HttpServletRequest request) {
        portal.requireAdmin(requireUser(request));
        return new AdminOverview(portal.accounts(), service.adminTeams());
    }

    @PostMapping(path = "/admin/codes", consumes = JSON)
    @ResponseStatus(HttpStatus.CREATED)
    IssuedCode issue(@RequestBody IssueCode input, HttpServletRequest request) {
        return portal.issue(requireUser(request), input);
    }

    @PutMapping(path = "/admin/accounts/{username}", consumes = JSON)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void accountStatus(@PathVariable String username, @RequestBody AccountStatus input, HttpServletRequest request) {
        if (input.suspended() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择账号状态");
        }
        portal.suspend(requireUser(request), username, input.suspended());
    }

    @PutMapping(path = "/admin/recruitments/{id}", consumes = JSON)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void moderate(@PathVariable long id, @RequestBody Moderation input, HttpServletRequest request) {
        if (input.hidden() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择招募展示状态");
        }
        service.moderate(id, requireUser(request), input.hidden());
    }

    private static Profile signIn(Login login, HttpServletRequest request) {
        request.getSession();
        request.changeSessionId();
        request.getSession().setAttribute("username", login.profile().username());
        request.getSession().setAttribute("version", login.version());
        return login.profile();
    }

    private String user(HttpServletRequest request, boolean allowUnbound) {
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute("username") instanceof String username)) {
            return null;
        }
        PortalService.Access access = portal.access(username);
        if (access.suspended() || !Long.valueOf(access.version()).equals(session.getAttribute("version"))) {
            session.invalidate();
            return null;
        }
        if (!allowUnbound && access.bindingRequired()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "请先绑定邮箱");
        }
        return username;
    }

    private String requireUser(HttpServletRequest request) {
        return requireUser(request, false);
    }

    private String requireSession(HttpServletRequest request) {
        return requireUser(request, true);
    }

    private String requireUser(HttpServletRequest request, boolean allowUnbound) {
        String username = user(request, allowUnbound);
        if (username == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "请先登录");
        }
        return username;
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> respond(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String, String> invalidBody() {
        return Map.of("message", "请求格式有误，请检查填写内容");
    }
}
