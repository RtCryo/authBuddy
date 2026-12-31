package com.homebuddy.auth.session;

import java.util.Optional;

/**
 * The clients of single sign-on. They are part of the code: a new product needs a change of the
 * root contract for its token audience anyway.
 */
enum Product {
    FINANZBUDDY("finanzbuddy", "finanz"),
    CALENDARBUDDY("calendarbuddy", "calendar"),
    VOICEBUDDY("voicebuddy", "voice");

    private final String clientId;
    private final String hostLabel;

    Product(String clientId, String hostLabel) {
        this.clientId = clientId;
        this.hostLabel = hostLabel;
    }

    String clientId() {
        return clientId;
    }

    String hostLabel() {
        return hostLabel;
    }

    static Optional<Product> byClientId(String clientId) {
        for (Product product : values()) {
            if (product.clientId.equals(clientId)) {
                return Optional.of(product);
            }
        }
        return Optional.empty();
    }
}
