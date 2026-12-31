package com.homebuddy.auth.session;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.web.util.UriUtils;

/** A valid authorization request: a known product, its exact callback address, and PKCE S256. */
record AuthorizationRequest(ProductHost host, String state, String codeChallenge) {

    private static final String S256 = "S256";

    /** An unpadded Base64url SHA-256 value. */
    private static final Pattern CHALLENGE = Pattern.compile("[A-Za-z0-9_-]{43}");

    /** Printable ASCII, as RFC 6749 allows, and short enough for an address. */
    private static final Pattern STATE = Pattern.compile("[\\x20-\\x7E]{1,512}");

    /** Reads the query; empty when a parameter is missing, repeated, or not valid. */
    static Optional<AuthorizationRequest> from(HttpServletRequest http, Hosts hosts) {
        try {
            return parse(http, hosts);
        } catch (IllegalStateException e) {
            // Tomcat refuses a malformed query with an exception that quotes the parameter's value,
            // so it must not reach the log.
            return Optional.empty();
        }
    }

    private static Optional<AuthorizationRequest> parse(HttpServletRequest http, Hosts hosts) {
        String clientId = single(http, "client_id");
        String redirectUri = single(http, "redirect_uri");
        String state = single(http, "state");
        String challenge = single(http, "code_challenge");
        if (state == null
                || !STATE.matcher(state).matches()
                || challenge == null
                || !CHALLENGE.matcher(challenge).matches()
                || !S256.equals(single(http, "code_challenge_method"))) {
            return Optional.empty();
        }
        return hosts.callback(clientId, redirectUri)
                .map(host -> new AuthorizationRequest(host, state, challenge));
    }

    /** The callback with the code and the state in the fragment, which no server receives. */
    URI callback(String code) {
        return URI.create(host.callback() + "#code=" + encode(code) + "&state=" + encode(state));
    }

    /** The sign-in page of the same auth host, with everything needed to come back here. */
    URI signInPage() {
        return URI.create(
                "/sign-in?client_id="
                        + encode(host.product().clientId())
                        + "&redirect_uri="
                        + encode(host.callback())
                        + "&state="
                        + encode(state)
                        + "&code_challenge="
                        + encode(codeChallenge)
                        + "&code_challenge_method="
                        + S256);
    }

    private static String single(HttpServletRequest http, String name) {
        String[] values = http.getParameterValues(name);
        return values != null && values.length == 1 ? values[0] : null;
    }

    private static String encode(String value) {
        return UriUtils.encode(value, StandardCharsets.UTF_8);
    }
}
