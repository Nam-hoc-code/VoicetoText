package com.service;

import com.model.JobState;
import com.model.JobStatus;
import com.repository.JobRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "app.storage-dir=./target/job-persistence-test-storage")
@AutoConfigureMockMvc
class JobPersistenceTests {
    @Autowired JobRepository jobs;
    @Autowired JobService service;
    @Autowired MockMvc mockMvc;
    private UUID createdId;

    @AfterEach
    void cleanUp() {
        if (createdId != null) {
            jobs.deleteById(createdId);
            Path jobDir = Path.of("./target/job-persistence-test-storage", createdId.toString());
            try (var paths = Files.exists(jobDir) ? Files.walk(jobDir) : java.util.stream.Stream.<Path>empty()) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                    try { Files.deleteIfExists(path); } catch (Exception ignored) { }
                });
            } catch (Exception ignored) { }
        }
    }

    @Test
    void statusAndProgressAreReadBackFromDatabase() {
        JobState job = newJob();
        job.update(JobStatus.CLEANING, 35, "Cleaning");
        jobs.saveAndFlush(job);

        JobState reloaded = jobs.findById(job.id).orElseThrow();
        assertEquals(JobStatus.CLEANING, reloaded.status);
        assertEquals(35, reloaded.progress);
        assertEquals(job.createdAt.truncatedTo(ChronoUnit.MILLIS), reloaded.createdAt.truncatedTo(ChronoUnit.MILLIS));
        assertEquals(job.updatedAt.truncatedTo(ChronoUnit.MILLIS), reloaded.updatedAt.truncatedTo(ChronoUnit.MILLIS));
    }

    @Test
    void startupRecoveryFailsInterruptedJobsAndKeepsTerminalJobs() {
        JobState active = newJob();
        active.update(JobStatus.EXTRACTING, 15, "Extracting");
        jobs.saveAndFlush(active);
        JobState complete = newJob();
        complete.update(JobStatus.COMPLETED, 100, "Done");
        jobs.saveAndFlush(complete);
        Path outputDir = Path.of("./target/job-persistence-test-storage", complete.id.toString());
        try {
            Files.createDirectories(outputDir);
            Files.writeString(outputDir.resolve("speech-clean.wav"), "test");
        } catch (Exception e) { throw new RuntimeException(e); }

        service.recoverInterruptedJobs();

        JobState recovered = jobs.findById(active.id).orElseThrow();
        assertEquals(JobStatus.FAILED, recovered.status);
        assertTrue(recovered.error.contains("khởi động lại"));
        assertEquals(JobStatus.COMPLETED, jobs.findById(complete.id).orElseThrow().status);
        assertEquals(outputDir.resolve("speech-clean.wav").toAbsolutePath().normalize(),
                service.result(complete.id, "audio").toAbsolutePath().normalize());
        jobs.deleteById(active.id);
    }

    @Test
    void completedJobWithMissingOutputReturnsNotFound() {
        JobState complete = new JobState(UUID.randomUUID(), false);
        complete.update(JobStatus.COMPLETED, 100, "Done");
        jobs.saveAndFlush(complete);
        createdId = complete.id;

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.result(complete.id, "audio"));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }

    @Test
    void deleteRemovesMetadataAndPerJobFiles() throws Exception {
        JobState complete = newJob();
        complete.update(JobStatus.COMPLETED, 100, "Done");
        jobs.saveAndFlush(complete);
        Path outputDir = Path.of("./target/job-persistence-test-storage", complete.id.toString());
        Files.createDirectories(outputDir);
        Files.writeString(outputDir.resolve("speech-clean.wav"), "test");

        service.delete(complete.id);

        assertFalse(jobs.existsById(complete.id));
        assertFalse(Files.exists(outputDir));
        createdId = null;
    }

    @Test
    void statusEndpointReadsPersistedJobAndActiveDeleteIsConflict() throws Exception {
        JobState active = newJob();
        active.update(JobStatus.CLEANING, 35, "Cleaning");
        jobs.saveAndFlush(active);

        mockMvc.perform(get("/api/jobs/{id}", active.id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLEANING"))
                .andExpect(jsonPath("$.progress").value(35));
        mockMvc.perform(delete("/api/jobs/{id}", active.id))
                .andExpect(status().isConflict());
    }

    @Test
    void missingAudioEndpointReturnsNotFoundAndTerminalDeleteReturnsNoContent() throws Exception {
        JobState complete = newJob();
        complete.update(JobStatus.COMPLETED, 100, "Done");
        jobs.saveAndFlush(complete);

        mockMvc.perform(get("/api/jobs/{id}/audio", complete.id))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/jobs/{id}", complete.id))
                .andExpect(status().isNoContent());
        assertFalse(jobs.existsById(complete.id));
        createdId = null;
    }

    @Test
    void requestedTranscriptIsPersistedAndDownloadedAsDocx() throws Exception {
        JobState complete = new JobState(UUID.randomUUID(), false, true);
        complete.update(JobStatus.COMPLETED, 100, "Done");
        jobs.saveAndFlush(complete);
        createdId = complete.id;
        Path outputDir = Path.of("./target/job-persistence-test-storage", complete.id.toString());
        Files.createDirectories(outputDir);
        Files.write(outputDir.resolve("transcript.docx"), new byte[]{1, 2, 3});

        assertTrue(jobs.findById(complete.id).orElseThrow().transcriptOutput);
        mockMvc.perform(get("/api/jobs/{id}/transcript", complete.id))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .contentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Content-Disposition", org.hamcrest.Matchers.containsString("transcript.docx")));
    }

    @Test
    void transcriptEndpointReturnsNotFoundWhenTranscriptWasNotRequested() {
        JobState complete = newJob();
        jobs.saveAndFlush(complete);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.result(complete.id, "transcript"));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }

    private JobState newJob() {
        JobState job = new JobState(UUID.randomUUID(), false);
        createdId = job.id;
        return job;
    }
}
