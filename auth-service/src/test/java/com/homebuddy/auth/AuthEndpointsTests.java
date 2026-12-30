package com.homebuddy.auth;

import static com.homebuddy.auth.HttpSupport.credentials;
import static com.homebuddy.auth.HttpSupport.postAtAuthHost;
import static org.assertj.core.api.Assertions.assertThat;

import com.homebuddy.auth.SignOnClient.Flow;
import com.nimbusds.jwt.SignedJWT;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

// All requests come from one client IP, so the default limit is raised out of the way here.
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "auth.rate-limit.max-attempts=1000")
class AuthEndpointsTests extends IntegrationTest {

    private static final String PASSWORD = "correct horse";

    @Value("${local.server.port}")
    int port;

    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;

    @Test
    void registerCreatesAnAccountAndReturnsTheEmailWithoutAToken() throws Exception {
        String email = newEmail();

        var reply = postAtAuthHost(port, "/auth/register", credentials(email, PASSWORD));

        assertThat(reply.status()).isEqualTo(201);
        assertThat(reply.json()).containsOnlyKeys("email").containsEntry("email", email);
        String hash = storedHash(email);
        assertThat(hash).startsWith("$2").isNotEqualTo(PASSWORD);
        assertThat(encoder.matches(PASSWORD, hash)).isTrue();
    }

    @Test
    void duplicateEmailInAnyCaseReturns409AndCreatesNothing() throws Exception {
        String email = newEmail();
        assertThat(postAtAuthHost(port, "/auth/register", credentials(email, PASSWORD)).status())
                .isEqualTo(201);

        var duplicate =
                postAtAuthHost(
                        port,
                        "/auth/register",
                        credentials(" " + email.toUpperCase() + " ", PASSWORD));

        assertThat(duplicate.status()).isEqualTo(409);
        assertThat(count(email)).isEqualTo(1);
    }

    @Test
    void invalidInputReturns400AndCreatesNothing() throws Exception {
        String email = newEmail();
        String twoByteChars = "é".repeat(37); // 74 bytes, over the BCrypt limit

        assertThat(
                        postAtAuthHost(
                                        port,
                                        "/auth/register",
                                        credentials("not-an-email", PASSWORD))
                                .status())
                .isEqualTo(400);
        assertThat(postAtAuthHost(port, "/auth/register", credentials(email, "1234567")).status())
                .isEqualTo(400);
        assertThat(
                        postAtAuthHost(port, "/auth/register", credentials(email, "x".repeat(73)))
                                .status())
                .isEqualTo(400);
        assertThat(
                        postAtAuthHost(port, "/auth/register", credentials(email, twoByteChars))
                                .status())
                .isEqualTo(400);
        assertThat(postAtAuthHost(port, "/auth/register", credentials(email, "")).status())
                .isEqualTo(400);
        assertThat(postAtAuthHost(port, "/auth/register", "{not json").status()).isEqualTo(400);
        assertThat(count(email)).isZero();
    }

    @Test
    void acceptsPasswordsAtTheByteLimits() throws Exception {
        assertThat(
                        postAtAuthHost(
                                        port,
                                        "/auth/register",
                                        credentials(newEmail(), "x".repeat(8)))
                                .status())
                .isEqualTo(201);
        assertThat(
                        postAtAuthHost(
                                        port,
                                        "/auth/register",
                                        credentials(newEmail(), "x".repeat(72)))
                                .status())
                .isEqualTo(201);
        assertThat(
                        postAtAuthHost(
                                        port,
                                        "/auth/register",
                                        credentials(newEmail(), "é".repeat(36)))
                                .status())
                .isEqualTo(201);
    }

    @Test
    void signInStartsASessionForTheAccountInAnyEmailCase() throws Exception {
        String email = newEmail();
        postAtAuthHost(port, "/auth/register", credentials(email, PASSWORD));
        SignOnClient client = new SignOnClient(port);

        var reply =
                client.send(
                        "POST",
                        "/auth/login",
                        SignOnClient.AUTH,
                        null,
                        credentials(email.toUpperCase(), PASSWORD));

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.json()).containsOnlyKeys("email").containsEntry("email", email);
        Flow flow = Flow.calendar();
        String code = client.authorize(flow, reply.cookie()).code();
        var jwt = SignedJWT.parse((String) client.exchange(flow, code).json().get("token"));
        assertThat(jwt.getJWTClaimsSet().getSubject()).isEqualTo(accountId(email).toString());
        assertThat(jwt.getJWTClaimsSet().getStringClaim("email")).isEqualTo(email);
        assertThat(jwt.getJWTClaimsSet().getAudience())
                .containsExactly("finanzbuddy", "calendarbuddy", "voicebuddy");
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheSame401() throws Exception {
        String email = newEmail();
        postAtAuthHost(port, "/auth/register", credentials(email, PASSWORD));

        var wrongPassword =
                postAtAuthHost(port, "/auth/login", credentials(email, "wrong password"));
        var unknownEmail = postAtAuthHost(port, "/auth/login", credentials(newEmail(), PASSWORD));
        var oversized = postAtAuthHost(port, "/auth/login", credentials(email, "x".repeat(80)));

        assertThat(wrongPassword.status()).isEqualTo(401);
        assertThat(unknownEmail.status()).isEqualTo(401);
        assertThat(oversized.status()).isEqualTo(401);
        assertThat(unknownEmail.body()).isEqualTo(wrongPassword.body());
        assertThat(wrongPassword.body()).doesNotContain(email);
    }

    @Test
    void loginRejectsInvalidInputWith400() throws Exception {
        assertThat(
                        postAtAuthHost(port, "/auth/login", credentials("not-an-email", PASSWORD))
                                .status())
                .isEqualTo(400);
        assertThat(postAtAuthHost(port, "/auth/login", credentials(newEmail(), "")).status())
                .isEqualTo(400);
    }

    private String newEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    private int count(String email) {
        return jdbc.queryForObject(
                "select count(*) from accounts where email_normalized = ?",
                Integer.class,
                email.trim().toLowerCase());
    }

    private UUID accountId(String email) {
        return jdbc.queryForObject(
                "select id from accounts where email_normalized = ?", UUID.class, email);
    }

    private String storedHash(String email) {
        return jdbc.queryForObject(
                "select password_hash from accounts where email_normalized = ?",
                String.class,
                email);
    }
}
