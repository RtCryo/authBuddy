package com.homebuddy.auth.session;

import com.homebuddy.auth.AuthMetrics;
import com.homebuddy.auth.ServerMode;
import com.homebuddy.auth.account.Account;
import com.homebuddy.auth.session.Outcome.Granted;
import com.homebuddy.auth.session.Outcome.OtherHost;
import com.homebuddy.auth.session.Outcome.Refused;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sign-in sessions with their codes and renewals (root capability {@code
 * homebuddy-single-sign-on}).
 *
 * <p>Lock order: whoever needs both locks the session before a code or renewal. Ending a session
 * deletes in the same order, so an exchange and a sign-out at the same time cannot deadlock, and
 * nothing can be added to a session that is being ended.
 */
@Service
@ServerMode
public class SignInSessions {

    /** The last use is written at most this often. */
    static final Duration USE_PRECISION = Duration.ofHours(1);

    /** Expired codes stay this long, so that a second use still ends the renewal of the first. */
    static final Duration CODE_RETENTION = Duration.ofHours(1);

    private static final Logger log = LoggerFactory.getLogger(SignInSessions.class);

    /** A new credential for a cookie and the time until its session ends at the latest. */
    public record NewCookie(String value, Duration maxAge) {}

    /** The account a token may be issued for. */
    record Identity(UUID accountId, String email) {}

    /** A successful exchange. */
    record Exchange(Identity identity, NewCookie renewal) {}

    private final SignInSessionRepository sessions;
    private final AuthorizationCodeRepository codes;
    private final RenewalRepository renewals;
    private final EntityManager entities;
    private final AuthMetrics metrics;
    private final Clock clock;

    SignInSessions(
            SignInSessionRepository sessions,
            AuthorizationCodeRepository codes,
            RenewalRepository renewals,
            EntityManager entities,
            AuthMetrics metrics,
            Clock clock) {
        this.sessions = sessions;
        this.codes = codes;
        this.renewals = renewals;
        this.entities = entities;
        this.metrics = metrics;
        this.clock = clock;
    }

    /**
     * Starts a session after a password was checked, and ends the one the browser had. Otherwise
     * products of the previous account would keep running after somebody else has signed in.
     */
    @Transactional
    public NewCookie start(UUID accountId, String base, String previousCookie) {
        Instant now = clock.instant();
        find(previousCookie)
                .ifPresent(session -> end(session, now, AuthMetrics.SessionEnd.REPLACED));
        String value = Secrets.next();
        SignInSession session =
                sessions.save(new SignInSession(Secrets.hash(value), accountId, base, now));
        return new NewCookie(value, Duration.between(now, session.latestEnd()));
    }

    /** The email of the active session. Does not count as use. */
    @Transactional(readOnly = true)
    public Optional<String> email(String sessionCookie) {
        Instant now = clock.instant();
        return find(sessionCookie)
                .filter(session -> session.isActiveAt(now))
                .map(session -> identity(session).email());
    }

    /** Issues a code; refused when the browser has no active session. */
    @Transactional
    Outcome<String> authorize(String sessionCookie, AuthorizationRequest request) {
        Instant now = clock.instant();
        SignInSession session = find(sessionCookie).orElse(null);
        if (session == null
                || !session.isActiveAt(now)
                || sessions.keep(session.getId()).isEmpty()) {
            return new Refused<>();
        }
        if (!session.getBase().equals(request.host().base())) {
            return new OtherHost<>();
        }
        recordUse(session, now);
        String code = Secrets.next();
        codes.save(
                new AuthorizationCode(
                        Secrets.hash(code),
                        session.getId(),
                        request.host(),
                        request.codeChallenge(),
                        now));
        return new Granted<>(code);
    }

    /**
     * Exchanges a code. Every request from the code's own host uses it up, whatever the result, and
     * a second one ends the renewal that the first one created.
     */
    @Transactional
    Outcome<Exchange> exchange(ProductHost host, TokenRequest request) {
        if (request.code() == null) {
            return new Refused<>();
        }
        Instant now = clock.instant();
        String codeHash = Secrets.hash(request.code());
        AuthorizationCode code = codes.findById(codeHash).orElse(null);
        if (code == null) {
            return new Refused<>();
        }
        if (!code.belongsTo(host)) {
            return new OtherHost<>();
        }
        if (sessions.keep(code.getSessionId()).isEmpty()) {
            return new Refused<>();
        }
        if (codes.use(codeHash, now) == 0) {
            codes.findRenewalId(codeHash).ifPresent(id -> renewals.end(id, now));
            log.warn("An authorization code was presented again; its renewal has ended");
            return new Refused<>();
        }
        SignInSession session = sessions.findById(code.getSessionId()).orElseThrow();
        if (code.isExpiredAt(now)
                || !session.isActiveAt(now)
                || !host.product().clientId().equals(request.clientId())
                || !host.callback().equals(request.redirectUri())
                || !Secrets.verifierMatches(request.codeVerifier(), code.getCodeChallenge())) {
            return new Refused<>();
        }
        String value = Secrets.next();
        Renewal renewal =
                renewals.save(
                        new Renewal(Secrets.hash(value), session.getId(), host.product(), now));
        codes.rememberRenewal(codeHash, renewal.getId());
        return new Granted<>(
                new Exchange(
                        identity(session),
                        new NewCookie(value, Duration.between(now, session.latestEnd()))));
    }

    /** The account of a renewal cookie whose session is active. */
    @Transactional
    Outcome<Identity> renew(ProductHost host, String renewalCookie) {
        Instant now = clock.instant();
        Renewal renewal = findRenewal(renewalCookie).orElse(null);
        SignInSession session =
                renewal == null ? null : sessions.findById(renewal.getSessionId()).orElse(null);
        if (session == null) {
            return new Refused<>();
        }
        if (!belongsTo(host, renewal, session)) {
            return new OtherHost<>();
        }
        if (renewal.hasEnded()
                || !session.isActiveAt(now)
                || sessions.keep(session.getId()).isEmpty()) {
            return new Refused<>();
        }
        recordUse(session, now);
        return new Granted<>(identity(session));
    }

    /**
     * Ends the session of every given renewal cookie, also of one that no longer renews; refused
     * when there is none, which is no error for signing out.
     */
    @Transactional
    Outcome<Void> signOut(ProductHost host, List<String> renewalCookies) {
        Outcome<Void> outcome = new Refused<>();
        for (String cookie : renewalCookies) {
            Outcome<Void> single = signOut(host, cookie);
            if (!(outcome instanceof Granted) && !(single instanceof Refused)) {
                outcome = single;
            }
        }
        return outcome;
    }

    private Outcome<Void> signOut(ProductHost host, String renewalCookie) {
        Renewal renewal = findRenewal(renewalCookie).orElse(null);
        SignInSession session =
                renewal == null ? null : sessions.findById(renewal.getSessionId()).orElse(null);
        if (session == null) {
            return new Refused<>();
        }
        if (!belongsTo(host, renewal, session)) {
            return new OtherHost<>();
        }
        end(session, clock.instant(), AuthMetrics.SessionEnd.SIGNED_OUT);
        return new Granted<>(null);
    }

    /** Ends the session of the auth host's own cookie. */
    @Transactional
    Outcome<Void> signOut(String authBase, String sessionCookie) {
        SignInSession session = find(sessionCookie).orElse(null);
        if (session == null) {
            return new Refused<>();
        }
        if (!session.getBase().equals(authBase)) {
            return new OtherHost<>();
        }
        end(session, clock.instant(), AuthMetrics.SessionEnd.SIGNED_OUT);
        return new Granted<>(null);
    }

    /** Deletes what no longer works. Validity never depends on it. */
    @Transactional
    void deleteExpired() {
        Instant now = clock.instant();
        int ended =
                sessions.deleteExpired(
                        now.minus(SignInSession.MAX_AGE), now.minus(SignInSession.MAX_IDLE));
        metrics.sessionsEnded(AuthMetrics.SessionEnd.EXPIRED, ended);
        codes.deleteExpired(now.minus(CODE_RETENTION));
    }

    private Optional<SignInSession> find(String cookie) {
        return cookie == null ? Optional.empty() : sessions.findByTokenHash(Secrets.hash(cookie));
    }

    private Optional<Renewal> findRenewal(String cookie) {
        return cookie == null ? Optional.empty() : renewals.findByTokenHash(Secrets.hash(cookie));
    }

    private static boolean belongsTo(ProductHost host, Renewal renewal, SignInSession session) {
        return renewal.belongsTo(host.product()) && session.getBase().equals(host.base());
    }

    private void recordUse(SignInSession session, Instant now) {
        sessions.recordUse(session.getId(), now, now.minus(USE_PRECISION));
    }

    /** Counts the end only for the request that deleted the session, and by its real reason. */
    private void end(SignInSession session, Instant now, AuthMetrics.SessionEnd reason) {
        int ended = sessions.end(session.getId());
        metrics.sessionsEnded(
                session.isActiveAt(now) ? reason : AuthMetrics.SessionEnd.EXPIRED, ended);
    }

    private Identity identity(SignInSession session) {
        Account account = entities.find(Account.class, session.getAccountId());
        return new Identity(account.getId(), account.getEmail());
    }
}
