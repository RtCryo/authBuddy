package com.homebuddy.auth;

import static com.homebuddy.auth.HttpSupport.credentials;
import static com.homebuddy.auth.HttpSupport.postAtAuthHost;
import static com.homebuddy.auth.SignOnClient.AUTH;
import static com.homebuddy.auth.SignOnClient.CALENDAR;
import static org.assertj.core.api.Assertions.assertThat;

import com.homebuddy.auth.SignOnClient.Flow;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskHolder;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "auth.rate-limit.max-attempts=1000",
            "management.defaults.metrics.export.enabled=true",
            "management.prometheus.metrics.export.enabled=true"
        })
class AuthMetricsTests extends IntegrationTest {

    @Value("${local.server.port}")
    int port;

    @Autowired MeterRegistry registry;
    @Autowired JdbcTemplate jdbc;
    @Autowired ScheduledTaskHolder scheduled;

    private double count(String name, String outcome) {
        var search = registry.find(name);
        if (outcome != null) {
            search = search.tag("outcome", outcome);
        }
        var counter = search.counter();
        return counter == null ? 0 : counter.count();
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void signInRegistrationAndTokenOutcomesAreCounted() throws Exception {
        String email = "metrics-" + UUID.randomUUID() + "@example.com";
        String body = credentials(email, "correct horse");
        double registered = count("authbuddy.registrations", "success");
        double rejected = count("authbuddy.registrations", "rejected");
        double ok = count("authbuddy.signin.attempts", "success");
        double invalid = count("authbuddy.signin.attempts", "invalid_credentials");
        double tokens = count("authbuddy.tokens.issued", null);

        assertThat(postAtAuthHost(port, "/auth/register", body).status()).isEqualTo(201);
        assertThat(postAtAuthHost(port, "/auth/register", body).status()).isEqualTo(409);
        assertThat(postAtAuthHost(port, "/auth/login", body).status()).isEqualTo(200);
        assertThat(
                        postAtAuthHost(port, "/auth/login", credentials(email, "wrong password"))
                                .status())
                .isEqualTo(401);

        assertThat(count("authbuddy.registrations", "success")).isEqualTo(registered + 1);
        assertThat(count("authbuddy.registrations", "rejected")).isEqualTo(rejected + 1);
        assertThat(count("authbuddy.signin.attempts", "success")).isEqualTo(ok + 1);
        assertThat(count("authbuddy.signin.attempts", "invalid_credentials"))
                .isEqualTo(invalid + 1);
        // Neither registering nor signing in issues a token.
        assertThat(count("authbuddy.tokens.issued", null)).isEqualTo(tokens);
    }

    @Test
    void aRefusedOriginIsNotCounted() throws Exception {
        SignOnClient client = new SignOnClient(port);
        String email = SignOnClient.newEmail();
        client.signIn(email);
        Map<Meter.Id, Double> before = businessCounts();

        for (String origin : new String[] {null, "https://example.com", CALENDAR}) {
            assertThat(client.login(email, origin, null).status()).isEqualTo(403);
            assertThat(client.register(email, origin, null).status()).isEqualTo(403);
            assertThat(client.register(SignOnClient.newEmail(), origin, null).status())
                    .isEqualTo(403);
        }

        assertThat(businessCounts()).isEqualTo(before);
    }

    private Map<Meter.Id, Double> businessCounts() {
        return registry.getMeters().stream()
                .filter(meter -> meter.getId().getName().startsWith("authbuddy."))
                .collect(Collectors.toMap(Meter::getId, meter -> ((Counter) meter).count()));
    }

    @Test
    void exchangesRenewalsAndEndedSessionsAreCounted() throws Exception {
        SignOnClient client = new SignOnClient(port);
        Flow flow = Flow.calendar();
        String email = SignOnClient.newEmail();
        String first = client.signIn(email);
        double tokens = count("authbuddy.tokens.issued", null);
        double exchanged = count("authbuddy.code.exchanges", "success");
        double renewed = count("authbuddy.renewals", "success");
        double signedOut = ended("signed_out");

        String renewal = client.open(flow, first);
        client.refresh(CALENDAR, renewal);
        client.refresh(CALENDAR, renewal);
        client.logout(CALENDAR, SignOnClient.RENEWAL, renewal);

        assertThat(count("authbuddy.code.exchanges", "success")).isEqualTo(exchanged + 1);
        assertThat(count("authbuddy.renewals", "success")).isEqualTo(renewed + 2);
        assertThat(ended("signed_out")).isEqualTo(signedOut + 1);
        assertThat(count("authbuddy.tokens.issued", null)).isEqualTo(tokens + 3);

        double notExchanged = count("authbuddy.code.exchanges", "refused");
        double notRenewed = count("authbuddy.renewals", "refused");
        client.exchange(flow, "unknown");
        client.send("POST", "/auth/token", "https://example.com", null, flow.exchange("unknown"));
        client.refresh(CALENDAR, renewal);
        client.refresh(null, renewal);
        client.logout(CALENDAR, SignOnClient.RENEWAL, renewal);
        assertThat(count("authbuddy.code.exchanges", "refused")).isEqualTo(notExchanged + 2);
        assertThat(count("authbuddy.renewals", "refused")).isEqualTo(notRenewed + 2);
        assertThat(ended("signed_out")).isEqualTo(signedOut + 1);
        assertThat(count("authbuddy.tokens.issued", null)).isEqualTo(tokens + 3);
    }

    @Test
    void replacedAndExpiredSessionsAreCountedByReason() throws Exception {
        SignOnClient client = new SignOnClient(port);
        String email = SignOnClient.newEmail();
        String first = client.signIn(email);
        double replaced = ended("replaced");
        double expired = ended("expired");
        double signedOut = ended("signed_out");

        String second = client.login(email, AUTH, SignOnClient.SESSION + "=" + first).cookie();
        assertThat(ended("replaced")).isEqualTo(replaced + 1);

        // A session that had already expired did not end by signing in or out.
        String expire = "update sign_in_sessions set last_used_at = now() - interval '31 days'";
        jdbc.update(
                expire + " where account_id = (select id from accounts where email = ?)", email);
        client.logout(AUTH, SignOnClient.SESSION, second);
        assertThat(ended("expired")).isEqualTo(expired + 1);
        assertThat(ended("replaced")).isEqualTo(replaced + 1);
        assertThat(ended("signed_out")).isEqualTo(signedOut);

        client.login(email, AUTH, null);
        client.login(email, AUTH, null);
        jdbc.update(
                expire + " where account_id = (select id from accounts where email = ?)", email);
        scheduled.getScheduledTasks().stream()
                .filter(task -> task.toString().contains("SessionCleanup"))
                .forEach(task -> task.getTask().getRunnable().run());
        assertThat(ended("expired")).isGreaterThanOrEqualTo(expired + 3);
    }

    private double ended(String reason) {
        return registry.get("authbuddy.sessions.ended").tag("reason", reason).counter().count();
    }

    @Test
    void businessMetricsCarryOnlyLabelsWithFixedValues() throws Exception {
        String email = "labels-" + UUID.randomUUID() + "@example.com";
        postAtAuthHost(port, "/auth/register", credentials(email, "correct horse"));
        postAtAuthHost(port, "/auth/login", credentials(email, "wrong password"));

        for (Meter meter : registry.getMeters()) {
            if (meter.getId().getName().startsWith("authbuddy.")) {
                String label =
                        meter.getId().getName().equals("authbuddy.sessions.ended")
                                ? "reason"
                                : "outcome";
                assertThat(meter.getId().getTags())
                        .allSatisfy(tag -> assertThat(tag.getKey()).isEqualTo(label));
            }
        }
    }

    @Test
    void prometheusEndpointIsPublicAndOtherActuatorPathsStayDenied() throws Exception {
        String email = "scrape-" + UUID.randomUUID() + "@example.com";
        postAtAuthHost(port, "/auth/login", credentials(email, "wrong password"));

        var scrape = get("/actuator/prometheus");

        assertThat(scrape.statusCode()).isEqualTo(200);
        assertThat(scrape.body())
                .contains(
                        "authbuddy_code_exchanges_total{outcome=\"success\"}",
                        "authbuddy_code_exchanges_total{outcome=\"refused\"}",
                        "authbuddy_renewals_total{outcome=\"success\"}",
                        "authbuddy_renewals_total{outcome=\"refused\"}",
                        "authbuddy_sessions_ended_total{reason=\"signed_out\"}",
                        "authbuddy_sessions_ended_total{reason=\"replaced\"}",
                        "authbuddy_sessions_ended_total{reason=\"expired\"}")
                .contains("authbuddy_signin_attempts_total", "jvm_memory_used_bytes", "outcome=");
        assertThat(scrape.body()).doesNotContain("@example.com");
        assertThat(get("/actuator/env").statusCode()).isIn(401, 403, 404);
        assertThat(get("/actuator/metrics").statusCode()).isIn(401, 403, 404);
    }
}
