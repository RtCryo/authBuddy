package com.homebuddy.auth;

import static com.homebuddy.auth.SignOnClient.AUTH;
import static com.homebuddy.auth.SignOnClient.CALENDAR;
import static com.homebuddy.auth.SignOnClient.FINANZ;
import static com.homebuddy.auth.SignOnClient.RENEWAL;
import static com.homebuddy.auth.SignOnClient.SESSION;
import static com.homebuddy.auth.SignOnClient.newEmail;
import static com.homebuddy.auth.SignOnClient.query;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.homebuddy.auth.SignOnClient.Flow;
import com.homebuddy.auth.SignOnClient.Reply;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.FixedRateTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;

/** The scenarios of the root capability homebuddy-single-sign-on that concern auth-service. */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "auth.rate-limit.max-attempts=100000",
            // The former setting, as an old .env still has it, must not reach any token.
            "JWT_EXPIRATION_MS=86400000"
        })
@Import(TestClock.Configuration.class)
class SingleSignOnTests extends IntegrationTest {

    private static final String LOCAL_AUTH = "https://auth.localhost";
    private static final String LOCAL_CALENDAR = "https://calendar.localhost";

    @Value("${local.server.port}")
    int port;

    @Autowired TestClock clock;
    @Autowired JdbcTemplate jdbc;
    @Autowired ScheduledTaskHolder scheduled;

    private SignOnClient client;

    @BeforeEach
    void connect() {
        client = new SignOnClient(port);
    }

    // --- signing in at the auth host ---

    @Test
    void registrationAndSignInAtTheAuthHostStartASessionWithoutAToken() throws Exception {
        String email = newEmail();

        Reply registered = client.register(email, AUTH, null);
        Reply signedIn = client.login(email, AUTH, null);

        assertThat(registered.status()).isEqualTo(201);
        assertThat(signedIn.status()).isEqualTo(200);
        for (Reply reply : List.of(registered, signedIn)) {
            assertThat(reply.json()).containsOnlyKeys("email").containsEntry("email", email);
            assertThat(reply.headers().allValues("Set-Cookie")).hasSize(1);
            assertThat(attributes(reply.setCookie()))
                    .contains("Path=/", "Secure", "HttpOnly", "SameSite=Lax", "Max-Age=7776000")
                    .noneMatch(attribute -> attribute.startsWith("Domain"));
            assertThat(reply.setCookie()).startsWith(SESSION + "=");
            assertThat(client.session(reply.cookie()).json()).containsEntry("email", email);
        }
    }

    @Test
    void otherOriginsAreRefusedTheSameWayWhateverTheyKnow() throws Exception {
        String email = newEmail();
        String existing = client.signIn(email);
        String unknown = newEmail();
        int before = sessionsOf(email);
        Set<String> answers = new HashSet<>();

        for (String origin :
                new String[] {
                    null,
                    "null",
                    "https://example.com",
                    CALENDAR,
                    FINANZ,
                    LOCAL_CALENDAR,
                    "https://voice." + SignOnClient.DOMAIN,
                    "http://auth." + SignOnClient.DOMAIN,
                    AUTH + ":443"
                }) {
            String cookie = SESSION + "=" + existing;
            String wrong = HttpSupport.credentials(email, "wrong password");
            for (Reply reply :
                    List.of(
                            client.login(email, origin, cookie),
                            client.send("POST", "/auth/login", origin, cookie, wrong),
                            client.login(unknown, origin, cookie),
                            client.register(email, origin, cookie),
                            client.register(unknown, origin, cookie))) {
                assertThat(reply.status()).as(origin).isEqualTo(403);
                assertThat(reply.setCookie()).isNull();
                assertNoStoreAndNoCors(reply);
                // Only the path differs between the two endpoints.
                answers.add(reply.body().replaceAll("/auth/(login|register)", ""));
            }
        }

        assertThat(answers).singleElement().asString().doesNotContain("token", "@");
        assertThat(sessionsOf(email)).isEqualTo(before);
        assertThat(client.session(existing).status()).isEqualTo(200);
        // None of the attempts created the unknown account.
        assertThat(client.register(unknown, AUTH, null).status()).isEqualTo(201);
    }

    @Test
    void aFailedSignInKeepsThePresentSession() throws Exception {
        String email = newEmail();
        String session = client.signIn(email);

        Reply wrong =
                client.send(
                        "POST",
                        "/auth/login",
                        AUTH,
                        SESSION + "=" + session,
                        HttpSupport.credentials(email, "wrong password"));

        assertThat(wrong.status()).isEqualTo(401);
        assertThat(wrong.setCookie()).isNull();
        assertThat(client.session(session).status()).isEqualTo(200);
    }

    @Test
    void anotherAccountSigningInEndsThePreviousSession() throws Exception {
        String first = client.signIn(newEmail());
        String renewal = client.open(Flow.calendar(), first);
        String second = newEmail();

        String session = client.register(second, AUTH, SESSION + "=" + first).cookie();

        assertThat(client.refresh(CALENDAR, renewal).status()).isEqualTo(401);
        assertThat(client.session(first).status()).isEqualTo(401);
        assertThat(client.session(session).json()).containsEntry("email", second);
    }

    // --- authorization ---

    @Test
    void aSignedInBrowserReceivesTheCodeInTheFragment() throws Exception {
        String session = client.signIn(newEmail());
        Flow flow = Flow.calendar();
        String state = "a b&c=d#e%+\"";

        Reply reply =
                client.send(
                        "GET",
                        "/auth/authorize" + flow.query(state),
                        null,
                        SESSION + "=" + session,
                        null);

        assertThat(reply.status()).isEqualTo(303);
        assertThat(reply.header("Location"))
                .startsWith(flow.callback() + "#code=")
                .endsWith("&state=a%20b%26c%3Dd%23e%25%2B%22")
                .doesNotContain("?");
        assertThat(reply.header("Cache-Control")).contains("no-store");
        assertThat(client.exchange(flow, reply.code()).status()).isEqualTo(200);
    }

    @Test
    void withoutASessionTheSignInPageKeepsTheAuthorization() throws Exception {
        Flow flow = Flow.calendar();

        Reply first = client.authorize(flow, null);

        assertThat(first.status()).isEqualTo(303);
        String target = first.header("Location");
        assertThat(target)
                .startsWith("/sign-in?client_id=calendarbuddy&redirect_uri=https%3A%2F%2F");

        String session = client.signIn(newEmail());
        String sameQuery = target.substring(target.indexOf('?'));
        Reply second =
                client.send(
                        "GET", "/auth/authorize" + sameQuery, null, SESSION + "=" + session, null);
        assertThat(second.status()).isEqualTo(303);
        assertThat(second.header("Location")).startsWith(flow.callback() + "#code=");
        assertThat(client.exchange(flow, second.code()).status()).isEqualTo(200);
        assertThat(client.authorize(flow, "unknown").header("Location")).startsWith("/sign-in?");
    }

    @Test
    void invalidAuthorizationsGetA400WithoutRedirectOrCode() throws Exception {
        String session = client.signIn(newEmail());
        Flow flow = Flow.calendar();
        String valid = flow.query("state");
        String challenge = flow.challenge();
        String callback = flow.callback();
        int before = codes();

        List<String> queries =
                List.of(
                        "",
                        valid.replace("client_id=calendarbuddy", "client_id=finanzbuddy"),
                        valid.replace("client_id=calendarbuddy", "client_id=unknown"),
                        valid.replace("state=state", "state="),
                        valid.replace("&state=state", ""),
                        valid.replace("state=state", "state=" + "x".repeat(513)),
                        valid.replace("state=state", "state=a%0Ab"),
                        valid.replace("=S256", "=plain"),
                        valid.replace("=S256", "=s256"),
                        valid.replace("&code_challenge_method=S256", ""),
                        valid.replace(challenge, ""),
                        valid.replace(challenge, challenge + "="),
                        valid.replace(challenge, challenge.substring(1)),
                        valid + "&client_id=calendarbuddy",
                        valid + "&redirect_uri=https%3A%2F%2Fexample.com%2Fauth%2Fcallback",
                        query(
                                "client_id",
                                "calendarbuddy",
                                "redirect_uri",
                                callback + "?x=1",
                                "state",
                                "s",
                                "code_challenge",
                                challenge,
                                "code_challenge_method",
                                "S256"));
        for (String query : queries) {
            for (String cookie : new String[] {null, SESSION + "=" + session}) {
                Reply reply = client.send("GET", "/auth/authorize" + query, null, cookie, null);
                assertThat(reply.status()).as(query).isEqualTo(400);
                assertThat(reply.header("Location")).as(query).isNull();
                assertThat(reply.body()).doesNotContain("example.com").doesNotContain(challenge);
            }
        }
        // A malformed escape, and one in a parameter nobody reads.
        for (String query : List.of(valid.replace("state=state", "state=%ZZ"), valid + "&x=%ZZ")) {
            assertThat(client.rawGet("/auth/authorize" + query, SESSION + "=" + session))
                    .startsWith("HTTP/1.1 400")
                    .doesNotContain("Location:");
        }
        assertThat(codes()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://calendar.homebuddy.home.arpa.example.com/auth/callback",
                "https://calendar.homebuddy.home.arpa:8443/auth/callback",
                "http://calendar.homebuddy.home.arpa/auth/callback",
                "https://calendar.homebuddy.home.arpa/auth/callback/x",
                "https://calendar.homebuddy.home.arpa/auth/callback?x=1"
            })
    void aSimilarCallbackIsRefused(String callback) throws Exception {
        String session = client.signIn(newEmail());

        Reply reply =
                client.send(
                        "GET",
                        "/auth/authorize"
                                + query(
                                        "client_id",
                                        "calendarbuddy",
                                        "redirect_uri",
                                        callback,
                                        "state",
                                        "s",
                                        "code_challenge",
                                        Flow.calendar().challenge(),
                                        "code_challenge_method",
                                        "S256"),
                        null,
                        SESSION + "=" + session,
                        null);

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.header("Location")).isNull();
    }

    @Test
    void theTwoGroupsOfHostsAreSeparate() throws Exception {
        String local = client.register(newEmail(), LOCAL_AUTH, null).cookie();
        Flow localFlow = new Flow("calendarbuddy", LOCAL_CALENDAR, Flow.newVerifier());

        assertThat(client.authorize(Flow.calendar(), local).status()).isEqualTo(400);

        String renewal = client.open(localFlow, local);
        assertThat(client.refresh(LOCAL_CALENDAR, renewal).status()).isEqualTo(200);
        assertThat(client.refresh(CALENDAR, renewal).status()).isEqualTo(403);
        assertThat(client.logout(AUTH, SESSION, local).status()).isEqualTo(403);
        assertThat(client.logout(LOCAL_AUTH, SESSION, local).status()).isEqualTo(204);
    }

    @Test
    void sessionTellsTheEmailOnlyWhileSignedIn() throws Exception {
        assertThat(client.session(null).status()).isEqualTo(401);
        assertThat(client.session("unknown").status()).isEqualTo(401);
        String email = newEmail();
        Reply reply = client.session(client.signIn(email));
        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.json()).containsOnlyKeys("email").containsEntry("email", email);
    }

    // --- exchange ---

    @Test
    void aCodeIsExchangedForATokenAndARenewalCookie() throws Exception {
        String email = newEmail();
        String session = client.signIn(email);
        clock.advance(Duration.ofDays(1));
        Flow flow = Flow.calendar();

        Reply reply = client.exchange(flow, client.authorize(flow, session).code());

        assertThat(reply.status()).isEqualTo(200);
        String account = accountId(email).toString();
        assertThat(reply.json())
                .containsOnlyKeys("token", "email", "accountId", "expiresInSeconds")
                .containsEntry("email", email)
                .containsEntry("accountId", account);
        assertThat(((Number) reply.json().get("expiresInSeconds")).longValue()).isEqualTo(900);
        JWTClaimsSet claims = claims(reply);
        assertThat(claims.getSubject()).isEqualTo(account);
        assertThat(claims.getStringClaim("email")).isEqualTo(email);
        assertThat(claims.getAudience())
                .containsExactly("finanzbuddy", "calendarbuddy", "voicebuddy");
        assertThat(lifetime(claims)).isEqualTo(Duration.ofMinutes(15));
        assertThat(reply.header("Cache-Control")).contains("no-store");
        assertThat(reply.setCookie()).startsWith(RENEWAL + "=");
        assertThat(attributes(reply.setCookie()))
                // One of the 90 days has passed.
                .contains(
                        "Path=/api/auth/",
                        "Secure",
                        "HttpOnly",
                        "SameSite=Strict",
                        "Max-Age=" + Duration.ofDays(89).toSeconds())
                .noneMatch(attribute -> attribute.startsWith("Domain"));
    }

    @Test
    void everyRefusedExchangeGetsTheSameAnswer() throws Exception {
        String session = client.signIn(newEmail());
        Flow flow = Flow.calendar();
        String unknown = client.exchange(flow, "unknown").body();

        List<String> bodies = new ArrayList<>();
        bodies.add(null);
        bodies.add("");
        bodies.add("null");
        bodies.add("[]");
        bodies.add("{not json");
        bodies.add("{}");
        String code = client.authorize(flow, session).code();
        bodies.add("{\"code\":\"" + code + "\"}");
        bodies.add(flow.exchange(code));
        code = client.authorize(flow, session).code();
        bodies.add(flow.exchange(code).replace("\"calendarbuddy\"", "\"finanzbuddy\""));
        bodies.add(flow.exchange(code));
        code = client.authorize(flow, session).code();
        bodies.add(new Flow("calendarbuddy", LOCAL_CALENDAR, flow.verifier()).exchange(code));
        bodies.add(flow.exchange(code));
        code = client.authorize(flow, session).code();
        bodies.add(flow.exchange(code, Flow.newVerifier()));
        bodies.add(flow.exchange(code));

        for (String body : bodies) {
            Reply reply = client.send("POST", "/auth/token", CALENDAR, null, body);
            assertThat(reply.status()).as(body).isEqualTo(400);
            assertThat(reply.body()).as(body).isEqualTo(unknown);
            assertThat(reply.setCookie()).as(body).isNull();
        }
    }

    @Test
    void aCodeIsValidFor60Seconds() throws Exception {
        String session = client.signIn(newEmail());
        Flow flow = Flow.calendar();
        String inTime = client.authorize(flow, session).code();
        clock.advance(Duration.ofSeconds(59));
        assertThat(client.exchange(flow, inTime).status()).isEqualTo(200);

        String late = client.authorize(flow, session).code();
        clock.advance(Duration.ofSeconds(61));
        assertThat(client.exchange(flow, late).status()).isEqualTo(400);
    }

    @Test
    void aSecondUseEndsTheRenewalOfTheFirst() throws Exception {
        String session = client.signIn(newEmail());
        Flow flow = Flow.calendar();
        String code = client.authorize(flow, session).code();
        String renewal = client.exchange(flow, code).cookie();
        String other = client.open(flow, session);
        assertThat(client.refresh(CALENDAR, renewal).status()).isEqualTo(200);

        // Even long after the code expired, as long as the cleanup keeps it.
        clock.advance(Duration.ofMinutes(50));
        assertThat(client.exchange(flow, code).status()).isEqualTo(400);

        assertThat(client.refresh(CALENDAR, renewal).status()).isEqualTo(401);
        assertThat(client.refresh(CALENDAR, other).status()).isEqualTo(200);
        assertThat(client.session(session).status()).isEqualTo(200);

        // The product still holds the ended cookie, and signing out with it ends the sign-in.
        assertThat(client.logout(CALENDAR, RENEWAL, renewal).status()).isEqualTo(204);
        assertThat(client.session(session).status()).isEqualTo(401);
        assertThat(client.refresh(CALENDAR, other).status()).isEqualTo(401);
    }

    @Test
    void aFieldOfTheWrongTypeStillUsesUpTheCode() throws Exception {
        String session = client.signIn(newEmail());
        Flow flow = Flow.calendar();
        String code = client.authorize(flow, session).code();

        String body = "{\"code\":\"" + code + "\",\"codeVerifier\":{}}";
        assertThat(client.send("POST", "/auth/token", CALENDAR, null, body).status())
                .isEqualTo(400);

        assertThat(client.exchange(flow, code).status()).isEqualTo(400);
    }

    @Test
    void aMalformedFormGetsTheAnswersOfAnyOtherRefusal() throws Exception {
        assertThat(client.rawForm("/auth/token", CALENDAR, "code=x%ZZ"))
                .startsWith("HTTP/1.1 400")
                .contains("The code is not valid");
        assertThat(client.rawForm("/auth/token", "https://example.com", "code=x%ZZ"))
                .startsWith("HTTP/1.1 403");
    }

    @Test
    void aSecondRenewalCookieFromASiblingHostIsNeverUsed() throws Exception {
        String own = client.signIn(newEmail());
        String foreign = client.signIn(newEmail());
        String ownRenewal = client.open(Flow.calendar(), own);
        String foreignRenewal = client.open(Flow.calendar(), foreign);
        String both = RENEWAL + "=" + foreignRenewal + "; " + RENEWAL + "=" + ownRenewal;

        assertThat(client.send("POST", "/auth/refresh", CALENDAR, both, null).status())
                .isEqualTo(401);

        assertThat(client.send("POST", "/auth/logout", CALENDAR, both, null).status())
                .isEqualTo(204);
        assertThat(client.session(own).status()).isEqualTo(401);
    }

    @Test
    void ofTwoParallelExchangesOneSucceedsAndItsRenewalEnds() throws Exception {
        String session = client.signIn(newEmail());
        for (int round = 0; round < 15; round++) {
            Flow flow = Flow.calendar();
            String code = client.authorize(flow, session).code();

            List<Reply> replies = parallel(2, () -> client.exchange(flow, code));

            assertThat(replies).extracting(Reply::status).containsExactlyInAnyOrder(200, 400);
            for (Reply reply : replies) {
                if (reply.status() == 200) {
                    assertThat(client.refresh(CALENDAR, reply.cookie()).status()).isEqualTo(401);
                }
            }
        }
    }

    @Test
    void aCodeOfAnEndedSessionGivesNoToken() throws Exception {
        String session = client.signIn(newEmail());
        Flow flow = Flow.calendar();
        String code = client.authorize(flow, session).code();

        client.logout(AUTH, SESSION, session);

        assertThat(client.exchange(flow, code).status()).isEqualTo(400);
    }

    // --- renewal ---

    @Test
    void aRenewalReturnsANewTokenAndLeavesTheCookie() throws Exception {
        String email = newEmail();
        String renewal = client.open(Flow.calendar(), client.signIn(email));
        clock.advance(Duration.ofMinutes(14));

        Reply reply = client.refresh(CALENDAR, renewal);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.setCookie()).isNull();
        assertThat(reply.header("Cache-Control")).contains("no-store");
        assertThat(reply.json())
                .containsOnlyKeys("token", "email", "accountId", "expiresInSeconds")
                .containsEntry("email", email);
        assertThat(lifetime(claims(reply))).isEqualTo(Duration.ofMinutes(15));
        assertThat(claims(reply).getIssueTime().toInstant())
                .isEqualTo(Instant.ofEpochSecond(clock.instant().getEpochSecond()));
    }

    @Test
    void aMissingOrUnknownCookieGets401AndIsNotRemoved() throws Exception {
        for (String cookie : new String[] {null, "unknown", ""}) {
            Reply reply = client.refresh(CALENDAR, cookie);
            assertThat(reply.status()).isEqualTo(401);
            assertThat(reply.setCookie()).isNull();
        }
    }

    @Test
    void tenParallelRenewalsAllSucceed() throws Exception {
        String renewal = client.open(Flow.calendar(), client.signIn(newEmail()));
        // The last use is due to be written, so the requests also compete for the row.
        clock.advance(Duration.ofHours(2));

        List<Reply> replies = parallel(10, () -> client.refresh(CALENDAR, renewal));

        assertThat(replies).extracting(Reply::status).containsOnly(200);
        for (Reply reply : replies) {
            assertThat(claims(reply).getSubject()).isNotBlank();
        }
    }

    @Test
    void sessionsAndRenewalsSurviveARestart() throws Exception {
        String session = client.signIn(newEmail());
        String renewal = client.open(Flow.calendar(), session);

        try (var restarted = application("--server.port=0").run()) {
            int newPort =
                    restarted.getEnvironment().getProperty("local.server.port", Integer.class);
            SignOnClient after = new SignOnClient(newPort);
            assertThat(after.refresh(CALENDAR, renewal).status()).isEqualTo(200);
            assertThat(after.session(session).status()).isEqualTo(200);
        }
    }

    // --- duration ---

    @Test
    void aSessionEndsAfter30DaysWithoutUse() throws Exception {
        String used = client.signIn(newEmail());
        String usedRenewal = client.open(Flow.calendar(), used);
        String unused = client.signIn(newEmail());
        String unusedRenewal = client.open(Flow.calendar(), unused);

        clock.advance(Duration.ofDays(29));
        assertThat(client.refresh(CALENDAR, usedRenewal).status()).isEqualTo(200);
        clock.advance(Duration.ofDays(2));

        assertThat(client.refresh(CALENDAR, usedRenewal).status()).isEqualTo(200);
        // The cleanup has not run, but the session no longer works anywhere.
        assertThat(client.refresh(CALENDAR, unusedRenewal).status()).isEqualTo(401);
        assertThat(client.session(unused).status()).isEqualTo(401);
        assertThat(client.authorize(Flow.finanz(), unused).header("Location"))
                .startsWith("/sign-in?");
    }

    @Test
    void aSessionEnds90DaysAfterThePasswordEvenWhenUsed() throws Exception {
        String session = client.signIn(newEmail());
        String renewal = client.open(Flow.calendar(), session);
        for (int week = 0; week < 12; week++) {
            clock.advance(Duration.ofDays(7));
            assertThat(client.refresh(CALENDAR, renewal).status()).isEqualTo(200);
        }
        clock.advance(Duration.ofDays(6).minusSeconds(1));
        assertThat(client.refresh(CALENDAR, renewal).status()).isEqualTo(200);

        clock.advance(Duration.ofSeconds(1));

        assertThat(client.refresh(CALENDAR, renewal).status()).isEqualTo(401);
        assertThat(client.session(session).status()).isEqualTo(401);
    }

    @Test
    void authorizationsAndRenewalsCountAsUseAtMostOnceAnHour() throws Exception {
        String email = newEmail();
        String session = client.signIn(email);
        String renewal = client.open(Flow.calendar(), session);
        Instant start = lastUsed(email);

        clock.advance(Duration.ofMinutes(59));
        client.refresh(CALENDAR, renewal);
        assertThat(lastUsed(email)).isEqualTo(start);

        clock.advance(Duration.ofMinutes(1));
        client.refresh(CALENDAR, renewal);
        assertThat(Duration.between(start, lastUsed(email))).isEqualTo(Duration.ofHours(1));

        clock.advance(Duration.ofHours(3));
        client.session(session);
        assertThat(Duration.between(start, lastUsed(email))).isEqualTo(Duration.ofHours(1));

        client.authorize(Flow.finanz(), session);
        assertThat(Duration.between(start, lastUsed(email))).isEqualTo(Duration.ofHours(4));
    }

    // --- signing out ---

    @Test
    void signingOutInOneProductEndsTheWholeSignIn() throws Exception {
        String email = newEmail();
        String session = client.signIn(email);
        String calendar = client.open(Flow.calendar(), session);
        String finanz = client.open(Flow.finanz(), session);
        Flow pending = Flow.calendar();
        String unusedCode = client.authorize(pending, session).code();
        String otherDevice = client.login(email, AUTH, null).cookie();
        String otherRenewal = client.open(Flow.calendar(), otherDevice);

        Reply reply = client.logout(FINANZ, RENEWAL, finanz);

        assertThat(reply.status()).isEqualTo(204);
        assertThat(reply.setCookie()).startsWith(RENEWAL + "=;");
        assertThat(attributes(reply.setCookie()))
                .contains("Path=/api/auth/", "Max-Age=0", "Secure", "HttpOnly", "SameSite=Strict");
        assertThat(client.refresh(FINANZ, finanz).status()).isEqualTo(401);
        assertThat(client.refresh(CALENDAR, calendar).status()).isEqualTo(401);
        assertThat(client.exchange(pending, unusedCode).status()).isEqualTo(400);
        assertThat(client.session(session).status()).isEqualTo(401);
        assertThat(client.authorize(Flow.calendar(), session).header("Location"))
                .startsWith("/sign-in?");
        assertThat(client.refresh(CALENDAR, otherRenewal).status()).isEqualTo(200);

        // Again with the old cookie, and without any: nothing else changes.
        assertThat(client.logout(FINANZ, RENEWAL, finanz).status()).isEqualTo(204);
        assertThat(client.logout(FINANZ, RENEWAL, null).status()).isEqualTo(204);
        assertThat(client.refresh(CALENDAR, otherRenewal).status()).isEqualTo(200);
    }

    @Test
    void signingOutAtTheAuthHostEndsTheSignIn() throws Exception {
        String session = client.signIn(newEmail());
        String renewal = client.open(Flow.calendar(), session);

        Reply reply = client.logout(AUTH, SESSION, session);

        assertThat(reply.status()).isEqualTo(204);
        assertThat(reply.setCookie()).startsWith(SESSION + "=;");
        assertThat(attributes(reply.setCookie())).contains("Path=/", "Max-Age=0", "Secure");
        assertThat(client.refresh(CALENDAR, renewal).status()).isEqualTo(401);
        assertThat(client.logout(AUTH, SESSION, session).status()).isEqualTo(204);
        assertThat(client.logout(AUTH, SESSION, null).status()).isEqualTo(204);
    }

    @Test
    void requestsDuringASignOutCannotReviveTheSession() throws Exception {
        for (int round = 0; round < 15; round++) {
            String email = newEmail();
            String session = client.signIn(email);
            String renewal = client.open(Flow.calendar(), session);
            Flow flow = Flow.finanz();
            String code = client.authorize(flow, session).code();
            clock.advance(Duration.ofHours(2).minusMinutes(1));
            String freshCode = client.authorize(flow, session).code();

            List<Reply> replies =
                    parallel(
                            List.of(
                                    () -> client.refresh(CALENDAR, renewal),
                                    () -> client.exchange(flow, freshCode),
                                    () -> client.exchange(flow, code),
                                    () -> client.authorize(flow, session),
                                    () -> client.logout(CALENDAR, RENEWAL, renewal),
                                    () -> client.refresh(CALENDAR, renewal)));

            assertThat(replies).extracting(Reply::status).allMatch(status -> status < 500);
            assertThat(replies.get(4).status()).isEqualTo(204);
            assertThat(sessionsOf(email)).isZero();
            assertThat(client.refresh(CALENDAR, renewal).status()).isEqualTo(401);
            if (replies.get(1).status() == 200) {
                assertThat(client.refresh(FINANZ, replies.get(1).cookie()).status()).isEqualTo(401);
            }
        }
    }

    // --- origins ---

    @Test
    void stateChangesRequireTheOriginOfTheCredential() throws Exception {
        String session = client.signIn(newEmail());
        String renewal = client.open(Flow.calendar(), session);
        Flow flow = Flow.calendar();
        String code = client.authorize(flow, session).code();

        for (String origin :
                new String[] {
                    null,
                    "null",
                    "https://example.com",
                    AUTH,
                    FINANZ,
                    LOCAL_CALENDAR,
                    "http://calendar.homebuddy.home.arpa",
                    CALENDAR + ":443"
                }) {
            Reply exchange = client.send("POST", "/auth/token", origin, null, flow.exchange(code));
            Reply refresh = client.refresh(origin, renewal);
            Reply logout = client.logout(origin, RENEWAL, renewal);
            for (Reply reply : List.of(exchange, refresh, logout)) {
                assertThat(reply.status()).as(origin).isEqualTo(403);
                assertThat(reply.setCookie()).isNull();
                assertThat(reply.body()).doesNotContain("token\"");
                assertNoStoreAndNoCors(reply);
            }
        }
        for (String origin : new String[] {null, "https://example.com", CALENDAR, LOCAL_AUTH}) {
            Reply logout = client.logout(origin, SESSION, session);
            assertThat(logout.status()).as(origin).isEqualTo(403);
            assertNoStoreAndNoCors(logout);
        }

        // Nothing was changed and the code was not used up.
        assertThat(client.exchange(flow, code).status()).isEqualTo(200);
        assertThat(client.refresh(CALENDAR, renewal).status()).isEqualTo(200);
        assertThat(client.session(session).status()).isEqualTo(200);
    }

    @Test
    void everyAnswerForbidsCachingAndCarriesNoCorsHeaders() throws Exception {
        String email = newEmail();
        Reply signIn = client.register(email, AUTH, null);
        String session = signIn.cookie();
        Flow flow = Flow.calendar();
        Reply authorize = client.authorize(flow, session);
        Reply exchange = client.exchange(flow, authorize.code());
        List<Reply> replies =
                List.of(
                        signIn,
                        client.login(email, CALENDAR, null),
                        authorize,
                        client.authorize(flow, null),
                        exchange,
                        client.exchange(flow, "unknown"),
                        client.refresh(CALENDAR, exchange.cookie()),
                        client.refresh(CALENDAR, null),
                        client.send("GET", "/auth/session", AUTH, SESSION + "=" + session, null),
                        client.session(null),
                        client.logout(CALENDAR, RENEWAL, exchange.cookie()));
        for (Reply reply : replies) {
            assertNoStoreAndNoCors(reply);
        }
        for (String path : List.of("token", "refresh", "logout", "session", "authorize")) {
            Reply preflight = client.send("OPTIONS", "/auth/" + path, CALENDAR, null, null);
            assertThat(preflight.status()).as(path).isEqualTo(403);
            assertNoStoreAndNoCors(preflight);
        }
    }

    @Test
    void onlyTheIntendedMethodsAndPathsAreOpen() throws Exception {
        for (String path : List.of("token", "refresh", "logout")) {
            assertThat(client.send("GET", "/auth/" + path, CALENDAR, null, null).status())
                    .isEqualTo(403);
        }
        for (String path : List.of("authorize", "session")) {
            assertThat(client.send("POST", "/auth/" + path, AUTH, null, null).status())
                    .isEqualTo(403);
            assertThat(client.send("HEAD", "/auth/" + path, AUTH, null, null).status())
                    .isEqualTo(403);
        }
        assertThat(client.send("GET", "/auth/other", AUTH, null, null).status()).isEqualTo(403);
    }

    // --- storage ---

    @Test
    void theTablesHoldNoneOfTheValuesTheBrowserReceived() throws Exception {
        String session = client.signIn(newEmail());
        Flow flow = Flow.calendar();
        String code = client.authorize(flow, session).code();
        String renewal = client.exchange(flow, code).cookie();

        for (String table : List.of("sign_in_sessions", "authorization_codes", "renewals")) {
            String rows = jdbc.queryForList("select * from " + table).toString();
            assertThat(rows)
                    .isNotEqualTo("[]")
                    .doesNotContain(session, code, renewal, flow.verifier());
        }
    }

    @Test
    void theHourlyCleanupDeletesOnlyWhatHasEnded() throws Exception {
        String idleEmail = newEmail();
        String idle = client.signIn(idleEmail);
        client.open(Flow.calendar(), idle);
        clock.advance(Duration.ofDays(20));
        String email = newEmail();
        String session = client.signIn(email);
        String renewal = client.open(Flow.calendar(), session);
        clock.advance(Duration.ofDays(11).minusMinutes(61));
        Flow old = Flow.calendar();
        client.exchange(old, client.authorize(old, session).code());
        clock.advance(Duration.ofMinutes(2));
        Flow recent = Flow.calendar();
        String recentCode = client.authorize(recent, session).code();
        String recentRenewal = client.exchange(recent, recentCode).cookie();
        clock.advance(Duration.ofMinutes(59));
        assertThat(sessionsOf(idleEmail)).isEqualTo(1);
        assertThat(codesOf(email)).isEqualTo(3);

        runCleanup();

        assertThat(sessionsOf(idleEmail)).isZero();
        assertThat(sessionsOf(email)).isEqualTo(1);
        // The recent code has expired but is kept, so that a second use is still noticed.
        assertThat(codesOf(email)).isEqualTo(1);
        assertThat(client.refresh(CALENDAR, renewal).status()).isEqualTo(200);
        assertThat(client.exchange(recent, recentCode).status()).isEqualTo(400);
        assertThat(client.refresh(CALENDAR, recentRenewal).status()).isEqualTo(401);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from renewals r left join sign_in_sessions s"
                                        + " on s.id = r.session_id where s.id is null",
                                Integer.class))
                .isZero();
    }

    @Test
    void theImportCommandDoesNotStartTheCleanup() {
        try (var context =
                application("--auth.mode=import-legacy").web(WebApplicationType.NONE).run()) {
            assertThat(context.containsBean("sessionCleanup")).isFalse();
            assertThat(context.getBeansOfType(ScheduledAnnotationBeanPostProcessor.class))
                    .isEmpty();
        }
    }

    @Test
    void theServiceDoesNotStartWithAnInvalidDomain() {
        assertThatThrownBy(
                        () ->
                                application(
                                                "--server.port=0",
                                                "--auth.homebuddy-domain=https://buddy.home.arpa/")
                                        .run())
                .hasStackTraceContaining("HOMEBUDDY_DOMAIN is not a valid host name");
    }

    // --- helpers ---

    private void runCleanup() {
        var tasks =
                scheduled.getScheduledTasks().stream()
                        .map(task -> task.getTask())
                        .filter(task -> task.toString().contains("SessionCleanup"))
                        .toList();
        assertThat(tasks).hasSize(1);
        FixedRateTask task = (FixedRateTask) tasks.getFirst();
        assertThat(task.getIntervalDuration()).isEqualTo(Duration.ofHours(1));
        task.getRunnable().run();
    }

    /** A second instance of the service on the same database. */
    private static SpringApplicationBuilder application(String... args) {
        List<String> properties =
                new ArrayList<>(
                        List.of(
                                "spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                                "spring.datasource.username=" + POSTGRES.getUsername(),
                                "spring.datasource.password=" + POSTGRES.getPassword(),
                                "auth.signing-key=" + CURRENT.privateKey().replace("\n", "\\n"),
                                "auth.session-cleanup.initial-delay=PT24H"));
        for (String arg : args) {
            properties.add(arg.substring(2));
        }
        // Command-line arguments take precedence over application.yml, unlike defaults.
        String[] arguments =
                properties.stream().map(property -> "--" + property).toArray(String[]::new);
        return new SpringApplicationBuilder(AuthServiceApplication.class) {
            @Override
            public org.springframework.context.ConfigurableApplicationContext run(
                    String... ignored) {
                return super.run(arguments);
            }
        };
    }

    private static List<Reply> parallel(int count, Callable<Reply> request) throws Exception {
        return parallel(java.util.Collections.nCopies(count, request));
    }

    private static List<Reply> parallel(List<Callable<Reply>> requests) throws Exception {
        CyclicBarrier start = new CyclicBarrier(requests.size());
        try (var threads = Executors.newFixedThreadPool(requests.size())) {
            List<Future<Reply>> futures = new ArrayList<>();
            for (Callable<Reply> request : requests) {
                futures.add(
                        threads.submit(
                                () -> {
                                    start.await();
                                    return request.call();
                                }));
            }
            List<Reply> replies = new ArrayList<>();
            for (Future<Reply> future : futures) {
                replies.add(future.get());
            }
            return replies;
        }
    }

    private static void assertNoStoreAndNoCors(Reply reply) {
        assertThat(reply.header("Cache-Control")).contains("no-store");
        assertThat(reply.headers().map().keySet())
                .noneMatch(name -> name.toLowerCase().startsWith("access-control-"));
    }

    private static List<String> attributes(String setCookie) {
        return List.of(setCookie.split("; "));
    }

    private static JWTClaimsSet claims(Reply reply) throws Exception {
        return SignedJWT.parse((String) reply.json().get("token")).getJWTClaimsSet();
    }

    private static Duration lifetime(JWTClaimsSet claims) {
        return Duration.between(
                claims.getIssueTime().toInstant(), claims.getExpirationTime().toInstant());
    }

    private UUID accountId(String email) {
        return jdbc.queryForObject("select id from accounts where email = ?", UUID.class, email);
    }

    private int sessionsOf(String email) {
        return jdbc.queryForObject(
                "select count(*) from sign_in_sessions where account_id = ?",
                Integer.class,
                accountId(email));
    }

    private int codesOf(String email) {
        return jdbc.queryForObject(
                "select count(*) from authorization_codes c join sign_in_sessions s"
                        + " on s.id = c.session_id where s.account_id = ?",
                Integer.class,
                accountId(email));
    }

    private int codes() {
        return jdbc.queryForObject("select count(*) from authorization_codes", Integer.class);
    }

    private Instant lastUsed(String email) {
        return jdbc.queryForObject(
                        "select last_used_at from sign_in_sessions where account_id = ?",
                        java.sql.Timestamp.class,
                        accountId(email))
                .toInstant();
    }
}
