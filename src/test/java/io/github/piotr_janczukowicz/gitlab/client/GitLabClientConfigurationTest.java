package io.github.piotr_janczukowicz.gitlab.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitListener;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.client.HttpCallObserver;
import io.github.piotr_janczukowicz.http.transport.ConditionalCacheConfiguration;
import io.github.piotr_janczukowicz.http.transport.HttpTransportConfiguration;
import io.github.piotr_janczukowicz.http.transport.RetryConfiguration;
import io.github.piotr_janczukowicz.pagination.PaginationConfiguration;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@UnitTest
class GitLabClientConfigurationTest {

    @Test
    void defaults_shouldTargetGitlabCom_whenNothingIsSet() {
        final GitLabClientConfiguration configuration = GitLabClientConfiguration.defaults();

        assertSoftly(softly -> {
            softly.assertThat(configuration.baseUri()).isEqualTo(URI.create("https://gitlab.com"));
            softly.assertThat(configuration.defaultHeaders()).isEqualTo(HttpHeaders.empty());
            softly.assertThat(configuration.transport())
                    .isEqualTo(HttpTransportConfiguration.builder().build());
            softly.assertThat(configuration.retry()).isEqualTo(RetryConfiguration.defaults());
            softly.assertThat(configuration.mutationInterval()).isEqualTo(Duration.ZERO);
            softly.assertThat(configuration.conditionalCache()).isEqualTo(ConditionalCacheConfiguration.defaults());
            softly.assertThat(configuration.callObserver()).isNull();
            softly.assertThat(configuration.allowInsecureHttp()).isFalse();
            softly.assertThat(configuration.flavor()).isEmpty();
            softly.assertThat(configuration.tier()).isEmpty();
            softly.assertThat(configuration.pagination()).isEqualTo(PaginationConfiguration.defaults());
        });
    }

    @Test
    void build_shouldKeepEveryValue_whenTheyAreSet() {
        final HttpCallObserver observer = event -> {};
        final HttpHeaders headers = HttpHeaders.of("X-Team", "platform");
        final PaginationConfiguration pagination =
                PaginationConfiguration.builder().perPage(50).build();
        final HttpTransportConfiguration transport =
                HttpTransportConfiguration.builder().maxConcurrentRequests(4).build();
        final ConditionalCacheConfiguration cache =
                ConditionalCacheConfiguration.builder().maxEntries(8).build();

        final GitLabClientConfiguration configuration = GitLabClientConfiguration.builder()
                .baseUri(URI.create("https://gitlab.example.test/gitlab"))
                .defaultHeaders(headers)
                .transport(transport)
                .mutationInterval(Duration.ofMillis(250))
                .conditionalCache(cache)
                .callObserver(observer)
                .allowInsecureHttp(true)
                .flavor(GitLabFlavor.DEDICATED)
                .tier(GitLabTier.ULTIMATE)
                .pagination(pagination)
                .build();

        assertSoftly(softly -> {
            softly.assertThat(configuration.baseUri()).isEqualTo(URI.create("https://gitlab.example.test/gitlab"));
            softly.assertThat(configuration.defaultHeaders()).isEqualTo(headers);
            softly.assertThat(configuration.transport()).isEqualTo(transport);
            softly.assertThat(configuration.mutationInterval()).isEqualTo(Duration.ofMillis(250));
            softly.assertThat(configuration.conditionalCache()).isSameAs(cache);
            softly.assertThat(configuration.callObserver()).isSameAs(observer);
            softly.assertThat(configuration.allowInsecureHttp()).isTrue();
            softly.assertThat(configuration.flavor()).contains(GitLabFlavor.DEDICATED);
            softly.assertThat(configuration.tier()).contains(GitLabTier.ULTIMATE);
            softly.assertThat(configuration.pagination()).isEqualTo(pagination);
        });
    }

    @Test
    void build_shouldRefuse_whenMutationIntervalIsNegative() {
        final GitLabClientConfiguration.Builder builder =
                GitLabClientConfiguration.builder().mutationInterval(Duration.ofMillis(-1));

        final Throwable thrown = catchThrowable(builder::build);

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("mutationInterval");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 101, 1000})
    void transport_shouldRefuseConcurrency_whenOutsideOneToOneHundred(final int maxConcurrentRequests) {
        final HttpTransportConfiguration.Builder transport =
                HttpTransportConfiguration.builder().maxConcurrentRequests(maxConcurrentRequests);

        final Throwable thrown = catchThrowable(transport::build);

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxConcurrentRequests");
    }

    @Test
    void baseUri_shouldRefuse_whenNull() {
        final GitLabClientConfiguration.Builder builder = GitLabClientConfiguration.builder();

        final Throwable thrown = catchThrowable(() -> builder.baseUri(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class);
    }

    @Test
    void retry_shouldKeepTheSettings_whenTheyAreSet() {
        final RetryConfiguration retry = RetryConfiguration.defaults();

        final GitLabClientConfiguration configuration =
                GitLabClientConfiguration.builder().retry(retry).build();

        assertThat(configuration.retry()).isSameAs(retry);
    }

    @Test
    void build_shouldRefuse_whenBaseUriHasAQuery() {
        final GitLabClientConfiguration.Builder builder =
                GitLabClientConfiguration.builder().baseUri(URI.create("https://gitlab.com?private_token=secret"));

        final Throwable thrown = catchThrowable(builder::build);

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("secret");
    }

    @Test
    void build_shouldKeepTheRateLimitListener_whenOneIsSet() {
        final GitLabRateLimitListener listener = snapshot -> {};

        final GitLabClientConfiguration configuration =
                GitLabClientConfiguration.builder().rateLimitListener(listener).build();

        assertThat(configuration.rateLimitListener()).isSameAs(listener);
    }

    @Test
    void defaults_shouldHaveNoRateLimitListener_whenNothingIsSet() {
        assertThat(GitLabClientConfiguration.defaults().rateLimitListener()).isNull();
    }

    @Test
    void build_shouldRefuse_whenDefaultHeadersSetTheUserAgent() {
        final GitLabClientConfiguration.Builder builder =
                GitLabClientConfiguration.builder().defaultHeaders(HttpHeaders.of("User-Agent", "other/1.0"));

        final Throwable thrown = catchThrowable(builder::build);

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("User-Agent");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"Authorization", "authorization", "PRIVATE-TOKEN", "private-token", "JOB-TOKEN", "Job-Token"})
    void build_shouldRefuse_whenDefaultHeadersSetACredential(final String name) {
        final GitLabClientConfiguration.Builder builder =
                GitLabClientConfiguration.builder().defaultHeaders(HttpHeaders.of(name, "secret-value"));

        final Throwable thrown = catchThrowable(builder::build);

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
        assertThat(thrown.getMessage())
                .containsIgnoringCase(name)
                .contains("GitLabAuthenticationProviders")
                .doesNotContain("secret-value");
    }

    @Test
    void build_shouldRefuse_whenRetrySwitchesRateLimitHandlingOff() {
        final GitLabClientConfiguration.Builder builder = GitLabClientConfiguration.builder()
                .retry(RetryConfiguration.builder()
                        .retryRateLimitedResponses(false)
                        .build());

        final Throwable thrown = catchThrowable(builder::build);

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("rate-limited");
    }
}
