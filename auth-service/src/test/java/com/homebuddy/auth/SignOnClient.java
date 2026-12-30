package com.homebuddy.auth;

import com.nimbusds.jose.util.JSONObjectUtils;
import java.net.Socket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What browsers and product pages send to auth-service during single sign-on. */
final class SignOnClient {

    static final String DOMAIN = "homebuddy.home.arpa";
    static final String AUTH = "https://auth." + DOMAIN;
    static final String CALENDAR = "https://calendar." + DOMAIN;
    static final String FINANZ = "https://finanz." + DOMAIN;
    static final String SESSION = "__Host-homebuddy-session";
    static final String RENEWAL = "__Secure-homebuddy-renewal";
    static final String PASSWORD = "correct horse";

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    private final int port;

    SignOnClient(int port) {
        this.port = port;
    }

    record Reply(int status, String body, java.net.http.HttpHeaders headers) {

        Map<String, Object> json() throws Exception {
            return JSONObjectUtils.parse(body);
        }

        String header(String name) {
            return headers.firstValue(name).orElse(null);
        }

        String setCookie() {
            List<String> values = headers.allValues("Set-Cookie");
            return values.isEmpty() ? null : values.getFirst();
        }

        /** The value of the cookie that the reply sets. */
        String cookie() {
            String header = setCookie();
            return header.substring(header.indexOf('=') + 1, header.indexOf(';'));
        }

        /** The code in the fragment of the callback. */
        String code() {
            return header("Location").replaceAll(".*#code=([^&]*)&.*", "$1");
        }
    }

    /** A PKCE verifier and the authorization of one product with it. */
    record Flow(String client, String origin, String verifier) {

        static Flow calendar() {
            return new Flow("calendarbuddy", CALENDAR, newVerifier());
        }

        static Flow finanz() {
            return new Flow("finanzbuddy", FINANZ, newVerifier());
        }

        static String newVerifier() {
            return (UUID.randomUUID() + "." + UUID.randomUUID()).substring(0, 64);
        }

        String callback() {
            return origin + "/auth/callback";
        }

        String challenge() {
            try {
                return Base64.getUrlEncoder()
                        .withoutPadding()
                        .encodeToString(
                                MessageDigest.getInstance("SHA-256")
                                        .digest(verifier.getBytes(StandardCharsets.US_ASCII)));
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }

        String query(String state) {
            return SignOnClient.query(
                    "client_id",
                    client,
                    "redirect_uri",
                    callback(),
                    "state",
                    state,
                    "code_challenge",
                    challenge(),
                    "code_challenge_method",
                    "S256");
        }

        String exchange(String code) {
            return exchange(code, verifier);
        }

        String exchange(String code, String codeVerifier) {
            return JSONObjectUtils.toJSONString(
                    Map.of(
                            "clientId", client,
                            "code", code,
                            "codeVerifier", codeVerifier,
                            "redirectUri", callback()));
        }
    }

    static String query(String... pairs) {
        StringBuilder query = new StringBuilder();
        for (int i = 0; i < pairs.length; i += 2) {
            query.append(i == 0 ? "?" : "&")
                    .append(pairs[i])
                    .append('=')
                    .append(URLEncoder.encode(pairs[i + 1], StandardCharsets.UTF_8));
        }
        return query.toString();
    }

    static String newEmail() {
        return "sso-" + UUID.randomUUID() + "@example.com";
    }

    /** Sends a request; {@code origin}, {@code cookie}, and {@code body} may be null. */
    Reply send(String method, String path, String origin, String cookie, String body)
            throws Exception {
        HttpRequest.Builder request =
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (origin != null) {
            request.header("Origin", origin);
        }
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        if (body == null) {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body));
        }
        HttpResponse<String> response =
                HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
        return new Reply(response.statusCode(), response.body(), response.headers());
    }

    /** The status line and body of a GET whose address java.net.URI would refuse to send. */
    String rawGet(String path, String cookie) throws Exception {
        try (Socket socket = new Socket("localhost", port)) {
            String request =
                    "GET "
                            + path
                            + " HTTP/1.1\r\nHost: localhost\r\nCookie: "
                            + cookie
                            + "\r\nConnection: close\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** The raw answer to a form, which auth-service does not expect anywhere. */
    String rawForm(String path, String origin, String body) throws Exception {
        try (Socket socket = new Socket("localhost", port)) {
            String request =
                    "POST "
                            + path
                            + " HTTP/1.1\r\nHost: localhost\r\nOrigin: "
                            + origin
                            + "\r\nContent-Type: application/x-www-form-urlencoded"
                            + "\r\nContent-Length: "
                            + body.length()
                            + "\r\nConnection: close\r\n\r\n"
                            + body;
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    Reply register(String email, String origin, String cookie) throws Exception {
        return send(
                "POST", "/auth/register", origin, cookie, HttpSupport.credentials(email, PASSWORD));
    }

    Reply login(String email, String origin, String cookie) throws Exception {
        return send(
                "POST", "/auth/login", origin, cookie, HttpSupport.credentials(email, PASSWORD));
    }

    /** Creates an account at the auth host and returns its session cookie value. */
    String signIn(String email) throws Exception {
        return register(email, AUTH, null).cookie();
    }

    Reply authorize(Flow flow, String session) throws Exception {
        return send(
                "GET",
                "/auth/authorize" + flow.query("state"),
                null,
                session == null ? null : SESSION + "=" + session,
                null);
    }

    Reply exchange(Flow flow, String code) throws Exception {
        return send("POST", "/auth/token", flow.origin(), null, flow.exchange(code));
    }

    /** Authorizes and exchanges, and returns the renewal cookie value. */
    String open(Flow flow, String session) throws Exception {
        return exchange(flow, authorize(flow, session).code()).cookie();
    }

    Reply refresh(String origin, String renewal) throws Exception {
        return send(
                "POST",
                "/auth/refresh",
                origin,
                renewal == null ? null : RENEWAL + "=" + renewal,
                null);
    }

    Reply logout(String origin, String cookieName, String value) throws Exception {
        return send(
                "POST",
                "/auth/logout",
                origin,
                value == null ? null : cookieName + "=" + value,
                null);
    }

    Reply session(String session) throws Exception {
        return send(
                "GET",
                "/auth/session",
                null,
                session == null ? null : SESSION + "=" + session,
                null);
    }
}
