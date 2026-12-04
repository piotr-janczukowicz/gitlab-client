package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.gitlab.client.GitLabClientConfiguration;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitDetector;
import io.github.piotr_janczukowicz.http.HttpHeaderNames;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProvider;
import io.github.piotr_janczukowicz.http.client.internal.ClientStack;
import io.github.piotr_janczukowicz.http.client.internal.RetryingTransports;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import io.github.piotr_janczukowicz.http.transport.RateLimitDetector;
import io.github.piotr_janczukowicz.http.transport.RetryConfiguration;
import io.github.piotr_janczukowicz.http.transport.RetryingHttpTransport;
import java.time.Clock;
import java.util.Set;

/**
 * Builds the transport stack of a GitLab client over a base transport. Outermost first: the conditional cache, retry
 * with rate-limit waits, pacing of requests that change state (only when the interval is not zero), a limit on the
 * requests in flight, and the base transport.
 */
public final class ClientStacks {

    // A response depends on the representation that Accept asks for, and on the user that an administrator acts as
    // with Sudo: both key the cache, so that one user's response is never replayed for another.
    private static final Set<String> CONDITIONAL_CACHE_VARYING_HEADERS =
            Set.of(HttpHeaderNames.ACCEPT, GitLabHeaders.SUDO);

    private ClientStacks() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Wraps {@code delegate} in the retry layer of the GitLab stack, with GitLab's rate-limit detector, a given pause
     * and a given clock.
     *
     * @param delegate transport to retry
     * @param retry retry settings
     * @param sleeper pause between attempts
     * @param clock time source for reset times and gate blocks
     * @return retrying transport that closes {@code delegate} when it is closed
     * @throws NullPointerException if an argument is {@code null}
     */
    public static RetryingHttpTransport retrying(
            final HttpTransport delegate,
            final RetryConfiguration retry,
            final RetryingHttpTransport.Sleeper sleeper,
            final Clock clock) {
        return RetryingTransports.create(delegate, retry, GitLabRateLimitDetector.INSTANCE, sleeper, clock);
    }

    /**
     * Stacks the decorators over {@code base} and starts the client that sends through them.
     *
     * @param base the transport that reaches the network; closed if the client is refused
     * @param auth source of the credentials
     * @param userAgent the {@code User-Agent} of every request
     * @param configuration the settings
     * @param retrying adds retry to a transport, with GitLab's rate-limit detector
     * @return a client builder, with the user agent set
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if {@code userAgent} is not visible ASCII
     */
    public static DefaultGitLabClient.Builder assemble(
            final HttpTransport base,
            final AuthenticationProvider auth,
            final String userAgent,
            final GitLabClientConfiguration configuration,
            final RetryLayer retrying) {
        final HttpTransport stack = ClientStack.assemble(
                base,
                requireNonNull(configuration, "configuration").transport(),
                configuration.retry(),
                GitLabRateLimitDetector.INSTANCE,
                configuration.mutationInterval(),
                configuration.conditionalCache(),
                CONDITIONAL_CACHE_VARYING_HEADERS,
                retrying::apply,
                "GitLab",
                configuration.baseUri());
        try {
            return DefaultGitLabClient.builder(stack, configuration, auth).userAgent(userAgent);
        } catch (final RuntimeException rejected) {
            stack.close();
            throw rejected;
        }
    }

    @FunctionalInterface
    public interface RetryLayer {

        /**
         * Wraps {@code delegate} in a retry layer.
         *
         * @param delegate transport to retry
         * @param retry retry settings
         * @param detector recognizes rate-limited responses
         * @return transport that closes {@code delegate} when it is closed
         */
        HttpTransport apply(HttpTransport delegate, RetryConfiguration retry, RateLimitDetector detector);
    }
}
