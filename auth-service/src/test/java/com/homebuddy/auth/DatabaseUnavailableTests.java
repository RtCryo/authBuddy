package com.homebuddy.auth;

import static com.homebuddy.auth.SignOnClient.CALENDAR;
import static org.assertj.core.api.Assertions.assertThat;

import com.homebuddy.auth.SignOnClient.Flow;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** A product takes 401 as "signed out", so a broken database must never look like it. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.hikari.connection-timeout=1000")
@DirtiesContext
class DatabaseUnavailableTests {

    /** Its own database, because the test stops it. */
    static final PostgreSQLContainer DATABASE = new PostgreSQLContainer("postgres:17-alpine");

    static {
        DATABASE.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
        registry.add("spring.datasource.username", DATABASE::getUsername);
        registry.add("spring.datasource.password", DATABASE::getPassword);
        registry.add("auth.signing-key", IntegrationTest.CURRENT::privateKey);
        registry.add("auth.session-cleanup.initial-delay", () -> "PT24H");
    }

    @Value("${local.server.port}")
    int port;

    @Autowired MeterRegistry registry;

    @Test
    void credentialsGetAServerErrorThatIsNotCountedAsRefused() throws Exception {
        SignOnClient client = new SignOnClient(port);
        String session = client.signIn(SignOnClient.newEmail());
        Flow flow = Flow.calendar();
        String renewal = client.open(flow, session);
        String code = client.authorize(flow, session).code();

        DATABASE.stop();

        assertThat(client.refresh(CALENDAR, renewal).status()).isGreaterThanOrEqualTo(500);
        assertThat(client.exchange(flow, code).status()).isGreaterThanOrEqualTo(500);
        assertThat(client.logout(CALENDAR, SignOnClient.RENEWAL, renewal).status())
                .isGreaterThanOrEqualTo(500);
        assertThat(client.session(session).status()).isGreaterThanOrEqualTo(500);
        assertThat(count("authbuddy.renewals", "refused")).isZero();
        assertThat(count("authbuddy.renewals", "success")).isZero();
        assertThat(count("authbuddy.code.exchanges", "refused")).isZero();
        assertThat(count("authbuddy.code.exchanges", "success")).isEqualTo(1);
    }

    private double count(String name, String outcome) {
        return registry.get(name).tag("outcome", outcome).counter().count();
    }
}
