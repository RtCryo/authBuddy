package com.homebuddy.auth;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/**
 * Business metrics for the central homeBuddy monitoring. The only labels are {@code outcome} and
 * {@code reason} from fixed sets, so the series count never depends on accounts, e-mail addresses,
 * or client addresses.
 */
@Component
@ServerMode
public class AuthMetrics {

    /** Outcomes of a sign-in attempt. */
    public enum SignIn {
        SUCCESS("success"),
        INVALID_CREDENTIALS("invalid_credentials"),
        RATE_LIMITED("rate_limited");

        private final String label;

        SignIn(String label) {
            this.label = label;
        }
    }

    /** Outcomes of a registration attempt. */
    public enum Registration {
        SUCCESS("success"),
        REJECTED("rejected"),
        DISABLED("disabled");

        private final String label;

        Registration(String label) {
            this.label = label;
        }
    }

    /** Outcomes of a code exchange and of a renewal. A server error is neither. */
    public enum Credential {
        SUCCESS("success"),
        REFUSED("refused");

        private final String label;

        Credential(String label) {
            this.label = label;
        }
    }

    /** Why a sign-in session ended. */
    public enum SessionEnd {
        SIGNED_OUT("signed_out"),
        REPLACED("replaced"),
        EXPIRED("expired");

        private final String label;

        SessionEnd(String label) {
            this.label = label;
        }
    }

    private final Counter[] signIns = new Counter[SignIn.values().length];
    private final Counter[] registrations = new Counter[Registration.values().length];
    private final Counter[] codeExchanges = new Counter[Credential.values().length];
    private final Counter[] renewals = new Counter[Credential.values().length];
    private final Counter[] sessionsEnded = new Counter[SessionEnd.values().length];
    private final Counter tokens;

    AuthMetrics(MeterRegistry registry) {
        for (SignIn outcome : SignIn.values()) {
            signIns[outcome.ordinal()] =
                    Counter.builder("authbuddy.signin.attempts")
                            .description("Sign-in attempts by outcome")
                            .tag("outcome", outcome.label)
                            .register(registry);
        }
        for (Registration outcome : Registration.values()) {
            registrations[outcome.ordinal()] =
                    Counter.builder("authbuddy.registrations")
                            .description("Registration attempts by outcome")
                            .tag("outcome", outcome.label)
                            .register(registry);
        }
        for (Credential outcome : Credential.values()) {
            codeExchanges[outcome.ordinal()] =
                    Counter.builder("authbuddy.code.exchanges")
                            .description("Authorization code exchanges by outcome")
                            .tag("outcome", outcome.label)
                            .register(registry);
            renewals[outcome.ordinal()] =
                    Counter.builder("authbuddy.renewals")
                            .description("Token renewals by outcome")
                            .tag("outcome", outcome.label)
                            .register(registry);
        }
        for (SessionEnd reason : SessionEnd.values()) {
            sessionsEnded[reason.ordinal()] =
                    Counter.builder("authbuddy.sessions.ended")
                            .description("Sign-in sessions ended by reason")
                            .tag("reason", reason.label)
                            .register(registry);
        }
        tokens =
                Counter.builder("authbuddy.tokens.issued")
                        .description("Account tokens issued")
                        .register(registry);
    }

    public void signIn(SignIn outcome) {
        signIns[outcome.ordinal()].increment();
    }

    public void registration(Registration outcome) {
        registrations[outcome.ordinal()].increment();
    }

    public void codeExchange(Credential outcome) {
        codeExchanges[outcome.ordinal()].increment();
    }

    public void renewal(Credential outcome) {
        renewals[outcome.ordinal()].increment();
    }

    public void sessionsEnded(SessionEnd reason, int count) {
        sessionsEnded[reason.ordinal()].increment(count);
    }

    public void tokenIssued() {
        tokens.increment();
    }
}
