package io.github.aganga2003728.minecraftpluginai.api;

import io.github.aganga2003728.minecraftpluginai.service.ProjectService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class ApiController {
    private final ProjectService projects;

    public ApiController(ProjectService projects) {
        this.projects = projects;
    }

    @PostMapping("/generate")
    public GenerateResponse generate(@RequestBody GenerateRequest request) {
        return projects.generate(request);
    }

    @PostMapping("/build")
    public ResponseEntity<BuildResponse> build(@RequestBody BuildRequest request) {
        // 当前 MVP 尚未接入隔离构建器，因此明确返回 501，不伪称已经生成 JAR。
        return ResponseEntity.status(501).body(projects.build(request));
    }

    @GetMapping("/projects/{id}/files")
    public Map<String, String> files(@PathVariable String id) {
        return projects.files(id);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(
            IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(Map.of("error", exception.getMessage()));
    }
}