package com.homebuddy.auth.session;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class SecretsTests {

    // The example of RFC 7636, appendix B.
    private static final String VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
    private static final String CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";

    @Test
    void comparesVerifierAndChallengeWithS256() {
        assertThat(Secrets.verifierMatches(VERIFIER, CHALLENGE)).isTrue();
        assertThat(Secrets.verifierMatches(CHALLENGE, CHALLENGE)).isFalse();
        assertThat(Secrets.verifierMatches(VERIFIER + "x", CHALLENGE)).isFalse();
        assertThat(Secrets.verifierMatches("short", CHALLENGE)).isFalse();
        assertThat(Secrets.verifierMatches("", CHALLENGE)).isFalse();
        assertThat(Secrets.verifierMatches(null, CHALLENGE)).isFalse();
    }

    @Test
    void credentialsHave256RandomBitsAndAreStoredAsSha256() {
        String credential = Secrets.next();

        assertThat(Base64.getUrlDecoder().decode(credential)).hasSize(32);
        assertThat(credential).isNotEqualTo(Secrets.next());
        assertThat(Secrets.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }
}
