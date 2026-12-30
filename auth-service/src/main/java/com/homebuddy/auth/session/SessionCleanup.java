package com.homebuddy.auth.session;

import com.homebuddy.auth.ServerMode;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Deletes expired sessions and codes every hour, only while the service runs as the server. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ServerMode
class SessionCleanup {

    private final SignInSessions sessions;

    SessionCleanup(SignInSessions sessions) {
        this.sessions = sessions;
    }

    @Scheduled(
            initialDelayString = "${auth.session-cleanup.initial-delay:PT1M}",
            fixedRateString = "PT1H")
    void run() {
        sessions.deleteExpired();
    }
}
