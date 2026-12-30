package cn.campus.competition;

import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/teams/{id}/analysis")
class TeamAnalysisController {
    record Request(String mode) {}
    private final CompetitionController sessions;
    private final TeamAnalysisService analysis;

    TeamAnalysisController(CompetitionController sessions, TeamAnalysisService analysis) {
        this.sessions = sessions;
        this.analysis = analysis;
    }

    @GetMapping
    TeamAnalysisService.Options options(@PathVariable long id, HttpServletRequest request) {
        return analysis.options(id, sessions.session(request).username());
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    TeamAnalysisService.Report analyze(@PathVariable long id, @RequestBody Request input, HttpServletRequest request) {
        String username = sessions.session(request).username();
        if (input.mode() == null || !java.util.Set.of("local", "agnes", "rules").contains(input.mode())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择分析方式");
        }
        return analysis.analyze(id, username, input.mode());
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
