package io.github.piotr_janczukowicz.gitlab.client.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.gitlab.client.GitLabClientConfiguration;
import io.github.piotr_janczukowicz.gitlab.client.GitLabFlavor;
import io.github.piotr_janczukowicz.gitlab.client.GitLabTier;
import io.github.piotr_janczukowicz.http.HttpBody;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;
import io.github.piotr_janczukowicz.http.client.internal.ClientBuilds;
import io.github.piotr_janczukowicz.test.http.ScriptedTransport;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import nl.altindag.log.LogCaptor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

@UnitTest
@Isolated
class DefaultGitLabClientTest {

    private static final URI BASE = URI.create("https://gitlab.example.test");
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void clock_shouldStampTheObservedQuota_whenAClockIsSet() throws IOException {
        final HttpHeaders quota = HttpHeaders.of(
                GitLabHeaders.RATE_LIMIT_LIMIT,
                "10",
                GitLabHeaders.RATE_LIMIT_REMAINING,
                "9",
                GitLabHeaders.RATE_LIMIT_RESET,
                "1767229200");
        final ScriptedTransport scripted = ScriptedTransport.replying(new HttpResponse(200, quota, HttpBody.absent()));

        try (DefaultGitLabClient client =
                builder(scripted).clock(Clock.fixed(NOW, ZoneOffset.UTC)).build()) {
            client.execute(HttpCall.get("/user"));

            assertThat(client.lastRateLimit())
                    .hasValueSatisfying(
                            snapshot -> assertThat(snapshot.observedAt()).isEqualTo(NOW));
        }
    }

    @Test
    void clock_shouldThrowNullPointerException_whenTheClockIsNull() {
        final DefaultGitLabClient.Builder builder = builder(ScriptedTransport.replying());

        final Throwable thrown = catchThrowable(() -> builder.clock(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("clock");
    }

    @Test
    void build_shouldLogTheBuildAtDebugLevel_whenTheClientIsBuilt() {
        final ScriptedTransport scripted = ScriptedTransport.replying();

        final List<String> logs;
        try (LogCaptor captor = LogCaptor.forClass(ClientBuilds.class)) {
            captor.setLogLevelToDebug();
            builder(scripted).build().close();
            logs = captor.getDebugLogs().stream()
                    .filter(line -> line.contains("gitlab.example.test"))
                    .toList();
        }

        assertThat(logs).singleElement().asString().contains("GitLab");
    }

    @Test
    void build_shouldLogTheFlavorAndTheTier_whenTheClientIsBuilt() {
        final ScriptedTransport scripted = ScriptedTransport.replying();
        final GitLabClientConfiguration configuration = GitLabClientConfiguration.builder()
                .baseUri(BASE)
                .flavor(GitLabFlavor.DEDICATED)
                .tier(GitLabTier.ULTIMATE)
                .build();

        final List<String> logs;
        try (LogCaptor captor = LogCaptor.forClass(ClientBuilds.class)) {
            captor.setLogLevelToDebug();
            DefaultGitLabClient.builder(scripted.transport(), configuration, AuthenticationProviders.bearer("t"))
                    .userAgent("gitlab-test/1.0")
                    .build()
                    .close();
            logs = captor.getDebugLogs().stream()
                    .filter(line -> line.contains("gitlab.example.test"))
                    .toList();
        }

        assertThat(logs).singleElement().asString().contains("flavor DEDICATED").contains("tier ULTIMATE");
    }

    @Test
    void lastRateLimit_shouldReadTheQuotaOfANamedThrottle_whenResponsesNameTheirThrottle() throws IOException {
        final ScriptedTransport scripted = ScriptedTransport.replying(
                throttled("throttle_authenticated_api", "9"), throttled("throttle_protected_paths", "4"));

        try (DefaultGitLabClient client = builder(scripted).build()) {
            client.execute(HttpCall.get("/user"));
            client.execute(HttpCall.get("/user"));

            assertSoftly(softly -> {
                softly.assertThat(client.lastRateLimit("throttle_authenticated_api"))
                        .hasValueSatisfying(
                                snapshot -> assertThat(snapshot.remaining()).isEqualTo(9));
                softly.assertThat(client.lastRateLimit("throttle_other")).isEmpty();
                softly.assertThat(client.lastRateLimits())
                        .containsOnlyKeys("throttle_authenticated_api", "throttle_protected_paths");
            });
        }
    }

    @Test
    void build_shouldCloseTheTransportAndRethrow_whenTheBaseUriIsPlainHttp() {
        final ScriptedTransport scripted = ScriptedTransport.replying();
        final DefaultGitLabClient.Builder builder = DefaultGitLabClient.builder(
                        scripted.transport(),
                        GitLabClientConfiguration.builder()
                                .baseUri(URI.create("http://gitlab.plain.example.test"))
                                .build(),
                        AuthenticationProviders.bearer("token"))
                .userAgent("gitlab-test/1.0");

        final Throwable thrown = catchThrowable(builder::build);

        assertSoftly(softly -> {
            softly.assertThat(thrown).isInstanceOf(IllegalStateException.class);
            softly.assertThat(scripted.isClosed()).isTrue();
        });
    }

    @Test
    void build_shouldCloseTheTransportAndThrowNullPointerException_whenNoUserAgentWasSet() {
        final ScriptedTransport scripted = ScriptedTransport.replying();
        final DefaultGitLabClient.Builder builder = DefaultGitLabClient.builder(
                scripted.transport(),
                GitLabClientConfiguration.builder().baseUri(BASE).build(),
                AuthenticationProviders.bearer("token"));

        final Throwable thrown = catchThrowable(builder::build);

        assertSoftly(softly -> {
            softly.assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("userAgent");
            softly.assertThat(scripted.isClosed()).isTrue();
        });
    }

    private static DefaultGitLabClient.Builder builder(final ScriptedTransport scripted) {
        return DefaultGitLabClient.builder(
                        scripted.transport(),
                        GitLabClientConfiguration.builder().baseUri(BASE).build(),
                        AuthenticationProviders.bearer("token"))
                .userAgent("gitlab-test/1.0");
    }

    private static HttpResponse throttled(final String name, final String remaining) {
        return new HttpResponse(
                200,
                HttpHeaders.of(
                        GitLabHeaders.RATE_LIMIT_LIMIT,
                        "10",
                        GitLabHeaders.RATE_LIMIT_REMAINING,
                        remaining,
                        GitLabHeaders.RATE_LIMIT_RESET,
                        "1767229200",
                        GitLabHeaders.RATE_LIMIT_NAME,
                        name),
                HttpBody.absent());
    }
}
