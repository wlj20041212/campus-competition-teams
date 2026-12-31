package cn.campus.competition;

import java.util.Map;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class TeamAnalysisController {
    record Request(String mode) {}
    record ExperimentRequest(String mode, Integer seed, Integer applicants, Integer samples) {}
    private final CompetitionController sessions;
    private final TeamAnalysisService analysis;

    TeamAnalysisController(CompetitionController sessions, TeamAnalysisService analysis) {
        this.sessions = sessions;
        this.analysis = analysis;
    }

    @GetMapping("/ai/options")
    TeamAnalysisService.Options options() {
        return analysis.options();
    }

    @GetMapping("/teams/{id}/analysis")
    TeamAnalysisService.Options options(@PathVariable long id, HttpServletRequest request) {
        return analysis.options(id, sessions.session(request).username());
    }

    @PostMapping(path = "/teams/{id}/analysis", consumes = MediaType.APPLICATION_JSON_VALUE)
    TeamAnalysisService.Report analyze(@PathVariable long id, @RequestBody Request input, HttpServletRequest request) {
        String username = sessions.session(request).username();
        return analysis.analyze(id, username, mode(input.mode()));
    }

    @PostMapping(path = "/ai/demo", consumes = MediaType.APPLICATION_JSON_VALUE)
    TeamAnalysisService.Report demo(@RequestBody Request input) {
        return analysis.demo(mode(input.mode()));
    }

    @PostMapping(path = "/ai/experiment", consumes = MediaType.APPLICATION_JSON_VALUE)
    TeamAnalysisService.Report experiment(@RequestBody ExperimentRequest input) {
        String mode = mode(input.mode());
        try {
            var config = new MatchingExperiment.Config(input.seed(), input.applicants(), input.samples());
            return analysis.experiment(mode, MatchingExperiment.run(config));
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, invalid.getMessage());
        }
    }

    private static String mode(String value) {
        if (value == null || !Set.of("local", "deepseek", "rules").contains(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择分析方式");
        }
        return value;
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
