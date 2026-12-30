package com.homebuddy.auth;

import static com.homebuddy.auth.HttpSupport.credentials;
import static com.homebuddy.auth.HttpSupport.postAtAuthHost;
import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RegistrationDisabledTests extends IntegrationTest {

    @DynamicPropertySource
    static void disableRegistration(DynamicPropertyRegistry registry) {
        registry.add("auth.registration-enabled", () -> "false");
    }

    @Value("${local.server.port}")
    int port;

    @Autowired JdbcTemplate jdbc;

    @Autowired MeterRegistry registry;

    @Test
    void registrationReturns403AndCreatesNothing() throws Exception {
        String email = "user-" + UUID.randomUUID() + "@example.com";

        var disabled = registry.get("authbuddy.registrations").tag("outcome", "disabled").counter();
        double before = disabled.count();

        var reply = postAtAuthHost(port, "/auth/register", credentials(email, "correct horse"));

        assertThat(reply.status()).isEqualTo(403);
        assertThat(disabled.count()).isEqualTo(before + 1);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from accounts where email_normalized = ?",
                                Integer.class,
                                email))
                .isZero();
    }

    @Test
    void anotherOriginIsRefusedAsSuchAndNotCounted() throws Exception {
        var disabled = registry.get("authbuddy.registrations").tag("outcome", "disabled").counter();
        double before = disabled.count();

        var reply =
                new SignOnClient(port)
                        .register(SignOnClient.newEmail(), SignOnClient.CALENDAR, null);

        assertThat(reply.status()).isEqualTo(403);
        assertThat(reply.body()).doesNotContain("Registration");
        assertThat(disabled.count()).isEqualTo(before);
    }

    @Test
    void signInStillWorksWhileRegistrationIsDisabled() throws Exception {
        String email = "user-" + UUID.randomUUID() + "@example.com";
        String hash =
                new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder()
                        .encode("correct horse");
        jdbc.update(
                "insert into accounts (id, email, email_normalized, password_hash)"
                        + " values (?, ?, ?, ?)",
                UUID.randomUUID(),
                email,
                email,
                hash);

        var reply = postAtAuthHost(port, "/auth/login", credentials(email, "correct horse"));

        assertThat(reply.status()).isEqualTo(200);
    }
}
