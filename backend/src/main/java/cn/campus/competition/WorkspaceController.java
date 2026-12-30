package cn.campus.competition;

import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import static cn.campus.competition.WorkspaceService.*;

@RestController
@RequestMapping("/api/teams/{id}/workspace")
class WorkspaceController {
    private static final String JSON = MediaType.APPLICATION_JSON_VALUE;
    private final CompetitionController sessions;
    private final WorkspaceService service;

    WorkspaceController(CompetitionController sessions, WorkspaceService service) {
        this.sessions = sessions;
        this.service = service;
    }

    @GetMapping
    Board board(@PathVariable long id, HttpServletRequest request) {
        return service.board(id, sessions.session(request).username());
    }

    @PostMapping(path = "/tasks", consumes = JSON)
    @ResponseStatus(HttpStatus.CREATED)
    Board create(@PathVariable long id, @RequestBody TaskInput input, HttpServletRequest request) {
        return service.save(id, sessions.session(request).username(), null, input);
    }

    @PutMapping(path = "/tasks/{taskId}", consumes = JSON)
    Board update(@PathVariable long id, @PathVariable long taskId, @RequestBody TaskInput input,
                 HttpServletRequest request) {
        return service.save(id, sessions.session(request).username(), taskId, input);
    }

    @DeleteMapping("/tasks/{taskId}")
    Board delete(@PathVariable long id, @PathVariable long taskId, @RequestParam long version,
                 HttpServletRequest request) {
        return service.delete(id, sessions.session(request).username(), taskId, version);
    }

    @PostMapping(path = "/messages", consumes = JSON)
    @ResponseStatus(HttpStatus.CREATED)
    Board message(@PathVariable long id, @RequestBody Message input, HttpServletRequest request) {
        return service.message(id, sessions.session(request).username(), input);
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> respond(ResponseStatusException error) {
        return sessions.respond(error);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String, String> invalidBody() {
        return sessions.invalidBody();
    }
}
