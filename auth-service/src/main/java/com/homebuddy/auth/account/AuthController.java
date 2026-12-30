package com.homebuddy.auth.account;

import com.homebuddy.auth.AuthMetrics;
import com.homebuddy.auth.ServerMode;
import com.homebuddy.auth.session.Hosts;
import com.homebuddy.auth.session.SessionCookies;
import com.homebuddy.auth.session.SignInSessions;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Registration and sign-in, for authBuddy's own pages only. Success starts a session; no token is
 * ever issued for a password. A request without the auth host's origin is refused before anything
 * else happens: it cannot test a password, use up attempts, or learn whether an account exists.
 */
@RestController
@RequestMapping("/auth")
@ServerMode
class AuthController {

    // One line per sign-in decision, so the log links to the request's trace (homebuddy-tracing).
    // Outcome only: never the e-mail address, account id, or client address.
    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final AccountService accounts;
    private final AttemptLimiter limiter;
    private final AuthMetrics metrics;
    private final Hosts hosts;
    private final SignInSessions sessions;

    AuthController(
            AccountService accounts,
            AttemptLimiter limiter,
            AuthMetrics metrics,
            Hosts hosts,
            SignInSessions sessions) {
        this.accounts = accounts;
        this.limiter = limiter;
        this.metrics = metrics;
        this.hosts = hosts;
        this.sessions = sessions;
    }

    @PostMapping("/register")
    ResponseEntity<AuthResponse> register(
            @Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        String authBase = requireAuthHost(http);
        Account account;
        try {
            limit("register", http, request.email());
            account = accounts.register(request.email(), request.password());
        } catch (ResponseStatusException e) {
            boolean disabled = e.getStatusCode().value() == HttpStatus.FORBIDDEN.value();
            metrics.registration(
                    disabled
                            ? AuthMetrics.Registration.DISABLED
                            : AuthMetrics.Registration.REJECTED);
            throw e;
        }
        metrics.registration(AuthMetrics.Registration.SUCCESS);
        return startSession(HttpStatus.CREATED, account, authBase, http);
    }

    @PostMapping("/login")
    ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        String authBase = requireAuthHost(http);
        // The attempt is recorded before authenticating so parallel guesses cannot overshoot the
        // limit; a successful sign-in is released again, so only failed attempts count.
        AttemptLimiter.Attempt attempt;
        try {
            attempt = limit("login", http, request.email());
        } catch (TooManyAttemptsException e) {
            metrics.signIn(AuthMetrics.SignIn.RATE_LIMITED);
            log.info("Sign-in rejected: rate limited");
            throw e;
        }
        Account account;
        try {
            account = accounts.authenticate(request.email(), request.password());
        } catch (ResponseStatusException e) {
            metrics.signIn(AuthMetrics.SignIn.INVALID_CREDENTIALS);
            log.info("Sign-in rejected: invalid credentials");
            throw e;
        }
        limiter.release(attempt);
        metrics.signIn(AuthMetrics.SignIn.SUCCESS);
        log.info("Sign-in succeeded");
        return startSession(HttpStatus.OK, account, authBase, http);
    }

    private String requireAuthHost(HttpServletRequest http) {
        return hosts.authBase(http)
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.FORBIDDEN, "The origin is not allowed"));
    }

    private AttemptLimiter.Attempt limit(String scope, HttpServletRequest http, String email) {
        AttemptLimiter.Attempt attempt =
                limiter.tryAcquire(scope, http.getRemoteAddr(), AccountService.normalize(email));
        if (attempt == null) {
            throw new TooManyAttemptsException(limiter.retryAfterSeconds());
        }
        return attempt;
    }

    private ResponseEntity<AuthResponse> startSession(
            HttpStatus status, Account account, String authBase, HttpServletRequest http) {
        var cookie = sessions.start(account.getId(), authBase, SessionCookies.session(http));
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, SessionCookies.startSession(cookie))
                .body(new AuthResponse(account.getEmail()));
    }
}
