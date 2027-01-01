package io.github.aganga2003728.minecraftpluginai.api;

import io.github.aganga2003728.minecraftpluginai.service.ProjectService;
import io.github.aganga2003728.minecraftpluginai.service.AiProviderException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.util.List;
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
        return ResponseEntity.ok(projects.build(request));
    }

    @GetMapping("/projects/{id}/files")
    public Map<String, String> files(@PathVariable String id) {
        return projects.files(id);
    }

    @GetMapping("/projects")
    public List<ProjectSummary> projects() {
        return projects.listProjects();
    }

    @GetMapping("/projects/{id}/artifacts/{filename}")
    public ResponseEntity<Resource> artifact(
            @PathVariable String id,
            @PathVariable String filename) {
        Path artifact = projects.artifact(id, filename);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(artifact.getFileName().toString())
                                .build()
                                .toString())
                .body(new FileSystemResource(artifact));
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return projects.status();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> handleBadRequest(
            IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(Map.of("error", exception.getMessage()));
    }

    @ExceptionHandler(AiProviderException.class)
    public ResponseEntity<Map<String, String>> handleAiProviderError(
            AiProviderException exception) {
        return ResponseEntity.status(exception.httpStatus())
                .body(Map.of("error", exception.getMessage()));
    }
}