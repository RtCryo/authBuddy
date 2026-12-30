package com.homebuddy.auth.session;

import com.homebuddy.auth.AuthMetrics;
import com.homebuddy.auth.ServerMode;
import com.homebuddy.auth.TokenService;
import com.homebuddy.auth.session.Outcome.Granted;
import com.homebuddy.auth.session.Outcome.OtherHost;
import com.homebuddy.auth.session.Outcome.Refused;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Authorization, exchange, renewal, and sign-out. Spring Security adds {@code Cache-Control:
 * no-store} to every response. Log lines name the decision only, never a credential.
 */
@RestController
@RequestMapping("/auth")
@ServerMode
class SessionController {

    private static final Logger log = LoggerFactory.getLogger(SessionController.class);

    /** More than any valid exchange needs. */
    private static final int MAX_BODY_BYTES = 16 * 1024;

    /** The answer to an exchange or a renewal. */
    record TokenResponse(String token, String email, UUID accountId, long expiresInSeconds) {

        /** Keeps the credentials out of any log line that prints the answer. */
        @Override
        public String toString() {
            return "TokenResponse";
        }
    }

    /** The answer to the auth host's page. */
    record SessionResponse(String email) {}

    private final Hosts hosts;
    private final SignInSessions sessions;
    private final TokenService tokens;
    private final AuthMetrics metrics;
    private final JsonMapper json;

    SessionController(
            Hosts hosts,
            SignInSessions sessions,
            TokenService tokens,
            AuthMetrics metrics,
            JsonMapper json) {
        this.hosts = hosts;
        this.sessions = sessions;
        this.tokens = tokens;
        this.metrics = metrics;
        this.json = json;
    }

    @GetMapping("/authorize")
    ResponseEntity<Void> authorize(HttpServletRequest http) {
        AuthorizationRequest request =
                AuthorizationRequest.from(http, hosts)
                        .orElseThrow(SessionController::invalidAuthorization);
        URI target =
                switch (sessions.authorize(SessionCookies.session(http), request)) {
                    case Granted<String>(String code) -> request.callback(code);
                    case Refused<String> _ -> request.signInPage();
                    case OtherHost<String> _ -> throw invalidAuthorization();
                };
        return ResponseEntity.status(HttpStatus.SEE_OTHER).location(target).build();
    }

    @GetMapping("/session")
    SessionResponse session(HttpServletRequest http) {
        return sessions.email(SessionCookies.session(http))
                .map(SessionResponse::new)
                .orElseThrow(SessionController::notSignedIn);
    }

    /**
     * Reads the body itself, so that the origin is checked first, a malformed body gets the same
     * answer as a wrong code, and no log level of the framework prints it.
     */
    @PostMapping("/token")
    ResponseEntity<TokenResponse> token(HttpServletRequest http) throws IOException {
        ProductHost host = hosts.product(http).orElse(null);
        Outcome<SignInSessions.Exchange> outcome =
                host == null ? new OtherHost<>() : sessions.exchange(host, read(http));
        if (outcome instanceof Granted<SignInSessions.Exchange>(var exchange)) {
            TokenResponse response = issue(exchange.identity());
            metrics.codeExchange(AuthMetrics.Credential.SUCCESS);
            return ResponseEntity.ok()
                    .header(HttpHeaders.SET_COOKIE, SessionCookies.startRenewal(exchange.renewal()))
                    .body(response);
        }
        metrics.codeExchange(AuthMetrics.Credential.REFUSED);
        log.info("Code exchange refused");
        throw outcome instanceof OtherHost
                ? wrongOrigin()
                : new ResponseStatusException(HttpStatus.BAD_REQUEST, "The code is not valid");
    }

    @PostMapping("/refresh")
    TokenResponse refresh(HttpServletRequest http) {
        ProductHost host = hosts.product(http).orElse(null);
        Outcome<SignInSessions.Identity> outcome =
                host == null
                        ? new OtherHost<>()
                        : sessions.renew(host, SessionCookies.renewal(http));
        if (outcome instanceof Granted<SignInSessions.Identity>(var identity)) {
            TokenResponse response = issue(identity);
            metrics.renewal(AuthMetrics.Credential.SUCCESS);
            return response;
        }
        metrics.renewal(AuthMetrics.Credential.REFUSED);
        throw outcome instanceof OtherHost ? wrongOrigin() : notSignedIn();
    }

    /** Answers 204 also when nobody is signed in, and removes the cookie of the calling host. */
    @PostMapping("/logout")
    ResponseEntity<Void> logout(HttpServletRequest http) {
        String authBase = hosts.authBase(http).orElse(null);
        ProductHost host = hosts.product(http).orElse(null);
        String session = SessionCookies.session(http);
        List<String> renewals = SessionCookies.renewals(http);
        Outcome<Void> outcome;
        // Each cookie works only from its own kind of host, so the other kind alone is refused.
        if (authBase != null && (session != null || renewals.isEmpty())) {
            outcome = sessions.signOut(authBase, session);
        } else if (host != null && (!renewals.isEmpty() || session == null)) {
            outcome = sessions.signOut(host, renewals);
        } else {
            outcome = new OtherHost<>();
        }
        if (outcome instanceof OtherHost) {
            throw wrongOrigin();
        }
        return ResponseEntity.noContent()
                .header(
                        HttpHeaders.SET_COOKIE,
                        authBase != null
                                ? SessionCookies.endSession()
                                : SessionCookies.endRenewal())
                .build();
    }

    private TokenResponse issue(SignInSessions.Identity identity) {
        return new TokenResponse(
                tokens.issueShortLived(identity.accountId(), identity.email()),
                identity.email(),
                identity.accountId(),
                TokenService.SHORT_LIFETIME.toSeconds());
    }

    /** Reads each field on its own, so that a wrong one does not hide the code to use up. */
    private TokenRequest read(HttpServletRequest http) throws IOException {
        byte[] body = http.getInputStream().readNBytes(MAX_BODY_BYTES);
        try {
            JsonNode fields = json.readTree(body);
            return new TokenRequest(
                    text(fields, "clientId"),
                    text(fields, "code"),
                    text(fields, "codeVerifier"),
                    text(fields, "redirectUri"));
        } catch (JacksonException e) {
            return TokenRequest.EMPTY;
        }
    }

    private static String text(JsonNode fields, String name) {
        return fields.path(name).stringValue(null);
    }

    private static ResponseStatusException invalidAuthorization() {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "The authorization request is not valid");
    }

    private static ResponseStatusException notSignedIn() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not signed in");
    }

    private static ResponseStatusException wrongOrigin() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "The origin is not allowed");
    }
}
