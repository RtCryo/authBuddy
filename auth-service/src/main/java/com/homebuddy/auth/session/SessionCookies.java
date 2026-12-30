package com.homebuddy.auth.session;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.springframework.http.ResponseCookie;

/** The two cookies of single sign-on. Neither has a {@code Domain}, so each stays on its host. */
public final class SessionCookies {

    /** On the auth host. {@code Lax}, because a product's redirect may come from another site. */
    static final String SESSION = "__Host-homebuddy-session";

    /** On a product's host, sent only to its authentication path. */
    static final String RENEWAL = "__Secure-homebuddy-renewal";

    private SessionCookies() {}

    /** The session cookie of the request, or {@code null}. */
    public static String session(HttpServletRequest request) {
        return read(request, SESSION);
    }

    static String renewal(HttpServletRequest request) {
        return read(request, RENEWAL);
    }

    /** The {@code Set-Cookie} value of a new session. */
    public static String startSession(SignInSessions.NewCookie cookie) {
        return sessionCookie(cookie.value(), cookie.maxAge());
    }

    static String endSession() {
        return sessionCookie("", Duration.ZERO);
    }

    static String startRenewal(SignInSessions.NewCookie cookie) {
        return renewalCookie(cookie.value(), cookie.maxAge());
    }

    static String endRenewal() {
        return renewalCookie("", Duration.ZERO);
    }

    private static String sessionCookie(String value, Duration maxAge) {
        return cookie(SESSION, value, maxAge).path("/").sameSite("Lax").build().toString();
    }

    private static String renewalCookie(String value, Duration maxAge) {
        return cookie(RENEWAL, value, maxAge)
                .path("/api/auth/")
                .sameSite("Strict")
                .build()
                .toString();
    }

    private static ResponseCookie.ResponseCookieBuilder cookie(
            String name, String value, Duration maxAge) {
        return ResponseCookie.from(name, value).httpOnly(true).secure(true).maxAge(maxAge);
    }

    private static String read(HttpServletRequest request, String name) {
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (cookie.getName().equals(name)) {
                    return cookie.getValue();
                }
            }
        }
        return null;
    }
}
