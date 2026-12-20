package com.repository;

import com.model.JobState;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface JobRepository extends JpaRepository<JobState, UUID> {
}
