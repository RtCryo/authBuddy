package com.homebuddy.auth.session;

import com.homebuddy.auth.AuthProperties;
import com.homebuddy.auth.ServerMode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

/**
 * The origins that take part in single sign-on: the auth host and every product, each under {@code
 * HOMEBUDDY_DOMAIN} and under {@code localhost}. This is the one place that decides which origin a
 * request has. Origins and callback addresses are compared as whole strings.
 */
@Component
@ServerMode
public class Hosts {

    private static final String LOCALHOST = "localhost";

    /** The rule of {@code scripts/homebuddy.sh}: at least two lower-case DNS labels. */
    private static final Pattern DOMAIN =
            Pattern.compile(
                    "(?=.{1,240}$)[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?"
                            + "(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+");

    private final Map<String, String> authOrigins = new HashMap<>();
    private final Map<String, ProductHost> productOrigins = new HashMap<>();

    Hosts(AuthProperties properties) {
        String domain = properties.homebuddyDomain();
        if (domain == null || !DOMAIN.matcher(domain).matches()) {
            throw new IllegalStateException(
                    "HOMEBUDDY_DOMAIN is not a valid host name; expected a name such as"
                            + " homebuddy.home.arpa, without a scheme, port, or path");
        }
        for (String base : List.of(domain, LOCALHOST)) {
            authOrigins.put("https://auth." + base, base);
            for (Product product : Product.values()) {
                ProductHost host = new ProductHost(product, base);
                productOrigins.put(host.origin(), host);
            }
        }
    }

    /** The base of the auth host that sent the request, if its {@code Origin} is an auth host. */
    public Optional<String> authBase(HttpServletRequest request) {
        return origin(request).map(authOrigins::get);
    }

    /** The product whose page sent the request, if its {@code Origin} is a product's. */
    Optional<ProductHost> product(HttpServletRequest request) {
        return origin(request).map(productOrigins::get);
    }

    /** The product host with exactly this callback address, if it belongs to the client. */
    Optional<ProductHost> callback(String clientId, String redirectUri) {
        return Product.byClientId(clientId)
                .flatMap(
                        product ->
                                productOrigins.values().stream()
                                        .filter(host -> host.product() == product)
                                        .filter(host -> host.callback().equals(redirectUri))
                                        .findFirst());
    }

    private static Optional<String> origin(HttpServletRequest request) {
        List<String> values = Collections.list(request.getHeaders(HttpHeaders.ORIGIN));
        return values.size() == 1 ? Optional.of(values.getFirst()) : Optional.empty();
    }
}
