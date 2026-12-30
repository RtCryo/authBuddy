package com.homebuddy.auth.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.homebuddy.auth.AuthProperties;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

class HostsTests {

    private final Hosts hosts = hosts("buddy.home.arpa");

    @ParameterizedTest
    @CsvSource({
        "finanzbuddy, https://finanz.buddy.home.arpa/auth/callback, buddy.home.arpa",
        "calendarbuddy, https://calendar.buddy.home.arpa/auth/callback, buddy.home.arpa",
        "voicebuddy, https://voice.buddy.home.arpa/auth/callback, buddy.home.arpa",
        "finanzbuddy, https://finanz.localhost/auth/callback, localhost",
        "calendarbuddy, https://calendar.localhost/auth/callback, localhost",
        "voicebuddy, https://voice.localhost/auth/callback, localhost"
    })
    void knowsTheSixCallbacks(String client, String callback, String base) {
        ProductHost host = hosts.callback(client, callback).orElseThrow();

        assertThat(host.product().clientId()).isEqualTo(client);
        assertThat(host.base()).isEqualTo(base);
        assertThat(host.callback()).isEqualTo(callback);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://calendar.buddy.home.arpa.example.com/auth/callback",
                "https://xcalendar.buddy.home.arpa/auth/callback",
                "https://calendar.homebuddy.home.arpa/auth/callback",
                "https://finanz.buddy.home.arpa/auth/callback",
                "https://auth.buddy.home.arpa/auth/callback",
                "https://monitoring.buddy.home.arpa/auth/callback",
                "https://calendar.buddy.home.arpa:443/auth/callback",
                "https://calendar.buddy.home.arpa:8443/auth/callback",
                "http://calendar.buddy.home.arpa/auth/callback",
                "https://CALENDAR.buddy.home.arpa/auth/callback",
                "https://user@calendar.buddy.home.arpa/auth/callback",
                "https://calendar.buddy.home.arpa/auth/callback/",
                "https://calendar.buddy.home.arpa/auth/callback/more",
                "https://calendar.buddy.home.arpa/auth/callback?next=1",
                "https://calendar.buddy.home.arpa/auth/callback#x",
                "https://calendar.buddy.home.arpa/auth/../auth/callback",
                "https://calendar.buddy.home.arpa/",
                ""
            })
    void refusesSimilarCallbacks(String callback) {
        assertThat(hosts.callback("calendarbuddy", callback)).isEmpty();
    }

    @Test
    void refusesUnknownClientsAndMissingValues() {
        String callback = "https://calendar.localhost/auth/callback";

        assertThat(hosts.callback("CalendarBuddy", callback)).isEmpty();
        assertThat(hosts.callback("grafana", callback)).isEmpty();
        assertThat(hosts.callback(null, callback)).isEmpty();
        assertThat(hosts.callback("calendarbuddy", null)).isEmpty();
    }

    @Test
    void recognizesOriginsOnlyAsWholeStrings() {
        assertThat(hosts.authBase(request("https://auth.buddy.home.arpa")))
                .contains("buddy.home.arpa");
        assertThat(hosts.authBase(request("https://auth.localhost"))).contains("localhost");
        assertThat(hosts.product(request("https://voice.localhost")))
                .contains(new ProductHost(Product.VOICEBUDDY, "localhost"));

        for (String origin :
                List.of(
                        "null",
                        "",
                        "http://auth.localhost",
                        "https://auth.localhost/",
                        "https://auth.localhost:443",
                        "https://auth.homebuddy.home.arpa",
                        "https://monitoring.localhost")) {
            assertThat(hosts.authBase(request(origin))).as(origin).isEmpty();
            assertThat(hosts.product(request(origin))).as(origin).isEmpty();
        }
        assertThat(hosts.authBase(request("https://voice.localhost"))).isEmpty();
        assertThat(hosts.product(request("https://auth.localhost"))).isEmpty();
        assertThat(hosts.product(request())).isEmpty();
        assertThat(hosts.product(request("https://voice.localhost", "https://voice.localhost")))
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://buddy.home.arpa/",
                "buddy.home.arpa:443",
                "buddy.home.arpa/",
                "Buddy.home.arpa",
                "buddy..arpa",
                ".home.arpa",
                "home.arpa.",
                "-buddy.home.arpa",
                "buddy home.arpa",
                "buddy.home.arpa\n",
                "localhost",
                "*.home.arpa",
                ""
            })
    void refusesAnInvalidDomainAndNamesTheSetting(String domain) {
        assertThatThrownBy(() -> hosts(domain))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("HOMEBUDDY_DOMAIN");
    }

    private static Hosts hosts(String domain) {
        return new Hosts(
                new AuthProperties(
                        null,
                        null,
                        List.of(),
                        "homebuddy-auth",
                        List.of(),
                        1,
                        true,
                        domain,
                        new AuthProperties.RateLimit(10, Duration.ofMinutes(1))));
    }

    private static MockHttpServletRequest request(String... origins) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        for (String origin : origins) {
            request.addHeader("Origin", origin);
        }
        return request;
    }
}
