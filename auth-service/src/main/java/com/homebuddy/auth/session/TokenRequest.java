package com.homebuddy.auth.session;

/** The body of an exchange. Every field may be missing; the exchange is refused then. */
record TokenRequest(String clientId, String code, String codeVerifier, String redirectUri) {

    static final TokenRequest EMPTY = new TokenRequest(null, null, null, null);

    /** Keeps the credentials out of any log line that prints the request. */
    @Override
    public String toString() {
        return "TokenRequest";
    }
}
