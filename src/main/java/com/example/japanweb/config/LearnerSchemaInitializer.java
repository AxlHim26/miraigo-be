package com.example.japanweb.config;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.io.IOException;

/** Idempotent PostgreSQL upgrade after Hibernate, until a full Flyway baseline is introduced. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class LearnerSchemaInitializer implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) throws IOException {
        // Execute as PostgreSQL script to preserve dollar-quoted DO blocks.
        jdbc.execute(new ClassPathResource("db/migration/V34__add_learner_workspace.sql")
            .getContentAsString(StandardCharsets.UTF_8));
        jdbc.execute(new ClassPathResource("db/migration/V35__remove_unused_lesson_videos.sql")
            .getContentAsString(StandardCharsets.UTF_8));
        jdbc.execute(new ClassPathResource("db/migration/V36__add_learner_state.sql")
            .getContentAsString(StandardCharsets.UTF_8));
    }
}
