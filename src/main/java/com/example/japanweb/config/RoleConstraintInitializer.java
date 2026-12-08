package com.example.japanweb.config;

import com.example.japanweb.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Hibernate writes a CHECK constraint listing the roles when it creates the users table, and
 * {@code ddl-auto: update} never changes it. Without this, a role added later cannot be saved
 * on an existing database.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RoleConstraintInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        List<String> definitions = jdbcTemplate.queryForList(
                "select pg_get_constraintdef(oid) from pg_constraint "
                        + "where conname = 'users_role_check' and conrelid = 'users'::regclass",
                String.class);
        boolean outdated = definitions.stream().anyMatch(definition ->
                Arrays.stream(User.Role.values()).anyMatch(role -> !definition.contains("'" + role.name() + "'")));
        if (!outdated) {
            return;
        }

        String roles = Arrays.stream(User.Role.values())
                .map(role -> "'" + role.name() + "'")
                .collect(Collectors.joining(", "));
        jdbcTemplate.execute("alter table users drop constraint users_role_check");
        jdbcTemplate.execute("alter table users add constraint users_role_check check (role in (" + roles + "))");
        log.info("Updated the role constraint of the users table to {}", roles);
    }
}
