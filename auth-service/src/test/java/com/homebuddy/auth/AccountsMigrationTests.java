package com.homebuddy.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class AccountsMigrationTests extends IntegrationTest {

    private static final String CHANGELOG = "db/changelog/db.changelog-master.yaml";
    private static final List<String> SIGN_IN_TABLES =
            List.of("sign_in_sessions", "authorization_codes", "renewals");

    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;

    @Test
    void createsAccountsTableWithExpectedColumns() {
        var columns =
                jdbc.queryForList(
                        "select column_name from information_schema.columns"
                                + " where table_name = 'accounts'",
                        String.class);

        assertThat(columns)
                .containsExactlyInAnyOrder(
                        "id",
                        "email",
                        "email_normalized",
                        "password_hash",
                        "created_at",
                        "updated_at");
    }

    @Test
    void rejectsDuplicateNormalizedEmail() {
        String normalized = "dup-" + UUID.randomUUID() + "@example.com";
        insert(normalized.toUpperCase(), normalized);

        assertThatThrownBy(() -> insert(normalized, normalized))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rollsBackAndReappliesCleanly() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            Database database =
                    DatabaseFactory.getInstance()
                            .findCorrectDatabaseImplementation(new JdbcConnection(connection));
            Liquibase liquibase =
                    new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), database);

            // The newest changeset holds the tables of single sign-on and leaves the accounts.
            liquibase.rollback(1, "");
            assertThat(tableExists("accounts")).isTrue();
            assertThat(SIGN_IN_TABLES).noneMatch(this::tableExists);

            liquibase.rollback(1, "");
            assertThat(tableExists("accounts")).isFalse();

            liquibase.update("");
            assertThat(tableExists("accounts")).isTrue();
            assertThat(SIGN_IN_TABLES).allMatch(this::tableExists);
        }
    }

    private void insert(String email, String normalized) {
        jdbc.update(
                "insert into accounts (id, email, email_normalized, password_hash)"
                        + " values (?, ?, ?, ?)",
                UUID.randomUUID(),
                email,
                normalized,
                "$2a$10$" + "x".repeat(53));
    }

    private boolean tableExists(String table) {
        return Boolean.TRUE.equals(
                jdbc.queryForObject(
                        "select exists (select 1 from information_schema.tables"
                                + " where table_name = ?)",
                        Boolean.class,
                        table));
    }
}
