package cn.campus.competition;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

@RestController
@RequestMapping("/api/experiments")
class ExperimentController {
    @PostMapping(path = "/run", consumes = MediaType.APPLICATION_JSON_VALUE)
    MatchingExperiment.Report run(@RequestBody JsonNode input) {
        return MatchingExperiment.run(new MatchingExperiment.Config(
                integer(input, "seed"), integer(input, "applicants"), integer(input, "samples")));
    }

    // Reject decimals and oversized numbers instead of silently rounding or truncating.
    private static Integer integer(JsonNode input, String key) {
        JsonNode node = input.path(key);
        return node.isIntegralNumber() && node.canConvertToInt() ? node.intValue() : null;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String, String> invalidConfig(IllegalArgumentException error) {
        return Map.of("message", error.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    Map<String, String> invalidBody() {
        return Map.of("message", "请用 JSON 提交实验参数");
    }
}
