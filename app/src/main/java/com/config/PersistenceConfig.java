package com.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Configuration
public class PersistenceConfig {
    @Bean
    public DataSource dataSource(@Value("${app.storage-dir}") String storageDir) throws IOException {
        Path storage = Path.of(storageDir).toAbsolutePath().normalize();
        Files.createDirectories(storage);
        String databasePath = storage.resolve("job-metadata").toString().replace('\\', '/');

        DriverManagerDataSource dataSource = new DriverManagerDataSource();
        dataSource.setDriverClassName("org.h2.Driver");
        dataSource.setUrl("jdbc:h2:file:" + databasePath);
        dataSource.setUsername("sa");
        dataSource.setPassword("");
        return dataSource;
    }
}
