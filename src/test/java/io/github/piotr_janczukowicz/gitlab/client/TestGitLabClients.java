package io.github.piotr_janczukowicz.gitlab.client;

import io.github.piotr_janczukowicz.gitlab.client.internal.ClientStacks;
import io.github.piotr_janczukowicz.gitlab.client.internal.DefaultGitLabClient;
import io.github.piotr_janczukowicz.gitlab.client.internal.GitLabRateLimitDetector;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProvider;
import io.github.piotr_janczukowicz.http.client.internal.RetryingTransports;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import io.github.piotr_janczukowicz.pagination.PaginationConfiguration;
import io.github.piotr_janczukowicz.test.TestClients;
import io.github.piotr_janczukowicz.test.http.TestRetryingTransports;
import io.github.piotr_janczukowicz.testsupport.MutableClock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class TestGitLabClients {

    private TestGitLabClients() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static GitLabClient raw(final HttpTransport transport) {
        return raw(transport, TestClients.configuration(TestClients.GITLAB_BASE));
    }

    public static GitLabClient raw(final HttpTransport transport, final GitLabClientConfiguration configuration) {
        return raw(transport, configuration, TestClients.auth());
    }

    public static GitLabClient raw(
            final HttpTransport transport,
            final GitLabClientConfiguration configuration,
            final AuthenticationProvider auth) {
        return DefaultGitLabClient.builder(transport, configuration, auth)
                .userAgent(TestClients.USER_AGENT)
                .build();
    }

    public static GitLabClient raw(
            final HttpTransport transport,
            final GitLabClientConfiguration configuration,
            final PaginationConfiguration pagination) {
        return raw(transport, copyOf(configuration).pagination(pagination).build());
    }

    private static GitLabClientConfiguration.Builder copyOf(final GitLabClientConfiguration configuration) {
        return GitLabClientConfiguration.builder()
                .baseUri(configuration.baseUri())
                .defaultHeaders(configuration.defaultHeaders())
                .transport(configuration.transport())
                .retry(configuration.retry())
                .mutationInterval(configuration.mutationInterval())
                .conditionalCache(configuration.conditionalCache())
                .rateLimitListener(configuration.rateLimitListener())
                .callObserver(configuration.callObserver())
                .allowInsecureHttp(configuration.allowInsecureHttp())
                .flavor(configuration.flavor().orElse(null))
                .tier(configuration.tier().orElse(null))
                .pagination(configuration.pagination());
    }

    public static GitLabClient defaultStack(final HttpTransport transport) {
        return defaultStack(transport, GitLabClientConfiguration.defaults());
    }

    public static GitLabClient defaultStack(
            final HttpTransport transport, final GitLabClientConfiguration configuration) {
        return defaultStack(transport, TestClients.auth(), configuration);
    }

    public static GitLabClient defaultStack(final HttpTransport transport, final AuthenticationProvider auth) {
        return defaultStack(transport, auth, GitLabClientConfiguration.defaults());
    }

    public static GitLabClient defaultStack(
            final HttpTransport transport,
            final AuthenticationProvider auth,
            final GitLabClientConfiguration configuration) {
        final MutableClock clock = new MutableClock(Instant.EPOCH);
        final List<Duration> sleeps = new ArrayList<>();
        return ClientStacks.assemble(
                        transport,
                        auth,
                        TestClients.USER_AGENT,
                        configuration,
                        (delegate, retry, detector) -> RetryingTransports.create(
                                delegate,
                                retry,
                                GitLabRateLimitDetector.INSTANCE,
                                TestRetryingTransports.recordingAndAdvancing(sleeps, clock)::sleep,
                                clock))
                .build();
    }
}
