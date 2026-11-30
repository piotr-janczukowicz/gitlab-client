package io.github.piotr_janczukowicz.gitlab.client.internal;

import io.github.piotr_janczukowicz.gitlab.client.GitLabClient;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitListener;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import io.github.piotr_janczukowicz.http.transport.RetryConfiguration;
import io.github.piotr_janczukowicz.test.TestClients;
import io.github.piotr_janczukowicz.test.http.TestRetryingTransports;
import java.util.function.UnaryOperator;
import java.util.random.RandomGenerator;
import org.jspecify.annotations.Nullable;

final class RateLimitStack
        extends io.github.piotr_janczukowicz.testsupport.client.RateLimitStack<GitLabClient, GitLabRateLimitListener> {

    RateLimitStack(final HttpTransport delegate) {
        this(delegate, builder -> builder);
    }

    RateLimitStack(final HttpTransport delegate, final UnaryOperator<RetryConfiguration.Builder> customize) {
        this(delegate, customize, null, null);
    }

    RateLimitStack(
            final HttpTransport delegate,
            final UnaryOperator<RetryConfiguration.Builder> customize,
            final @Nullable RandomGenerator random,
            final TestRetryingTransports.@Nullable Pause pause) {
        this(delegate, customize, random, pause, null);
    }

    private RateLimitStack(
            final HttpTransport delegate,
            final UnaryOperator<RetryConfiguration.Builder> customize,
            final @Nullable RandomGenerator random,
            final TestRetryingTransports.@Nullable Pause pause,
            final @Nullable GitLabRateLimitListener listener) {
        super(
                delegate,
                GitLabRateLimitDetector.INSTANCE,
                TestClients.auth(),
                (transport, credential, quota) -> DefaultGitLabClient.builder(
                                transport,
                                TestClients.configurationBuilder(TestClients.GITLAB_BASE)
                                        .rateLimitListener(quota)
                                        .build(),
                                credential)
                        .userAgent(TestClients.USER_AGENT)
                        .build(),
                customize,
                random,
                pause,
                listener);
    }

    static RateLimitStack listening(final HttpTransport delegate, final GitLabRateLimitListener listener) {
        return new RateLimitStack(delegate, builder -> builder, null, null, listener);
    }
}
