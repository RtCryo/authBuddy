package com.homebuddy.auth.session;

/**
 * A product under one group of hosts.
 *
 * @param base {@code HOMEBUDDY_DOMAIN} or {@code localhost}
 */
record ProductHost(Product product, String base) {

    String origin() {
        return "https://" + product.hostLabel() + "." + base;
    }

    /** The only address that receives codes for this product. */
    String callback() {
        return origin() + "/auth/callback";
    }
}
