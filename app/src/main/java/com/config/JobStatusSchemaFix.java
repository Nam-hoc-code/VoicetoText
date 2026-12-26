package com.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Converts persisted H2 enum columns to VARCHAR so enum additions need no data reset. */
@Component
public class JobStatusSchemaFix implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(JobStatusSchemaFix.class);
    private final JdbcTemplate jdbc;

    public JobStatusSchemaFix(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        String dataType = jdbc.queryForObject("""
                SELECT DATA_TYPE
                FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = CURRENT_SCHEMA()
                  AND TABLE_NAME = 'PROCESSING_JOBS'
                  AND COLUMN_NAME = 'STATUS'
                """, String.class);
        if ("ENUM".equalsIgnoreCase(dataType)) {
            jdbc.execute("ALTER TABLE processing_jobs ALTER COLUMN status SET DATA TYPE VARCHAR(24)");
            log.info("Converted processing_jobs.status from H2 ENUM to VARCHAR(24)");
        } else {
            log.info("processing_jobs.status already uses {}; no schema conversion needed", dataType);
        }
    }
}
