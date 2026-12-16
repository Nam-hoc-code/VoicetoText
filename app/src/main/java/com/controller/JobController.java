package com.controller;

import com.model.JobInfo;
import com.service.JobService;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;

@RestController
public class JobController {
    private final JobService jobs;
    public JobController(JobService jobs) { this.jobs = jobs; }

    @PostMapping(value = "/api/jobs", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public JobInfo create(@RequestParam("file") MultipartFile file,
                          @RequestParam(defaultValue = "false") boolean includeVideo) {
        return jobs.create(file, includeVideo);
    }

    @GetMapping("/api/jobs/{id}")
    public JobInfo get(@PathVariable UUID id) { return jobs.get(id); }

    @GetMapping("/api/jobs/{id}/audio")
    public ResponseEntity<Resource> audio(@PathVariable UUID id) { return download(id, "audio"); }

    @GetMapping("/api/jobs/{id}/video")
    public ResponseEntity<Resource> video(@PathVariable UUID id) { return download(id, "video"); }

    @DeleteMapping("/api/jobs/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        jobs.delete(id);
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<Resource> download(UUID id, String kind) {
        var path = jobs.result(id, kind);
        if (!Files.isRegularFile(path)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy file kết quả");
        String filename = kind.equals("audio") ? "speech-clean.wav" : "cleaned-video.mp4";
        MediaType type = kind.equals("audio") ? MediaType.parseMediaType("audio/wav") : MediaType.parseMediaType("video/mp4");
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
                .body(new FileSystemResource(path));
    }
}
