package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.client.internal.ClientStacks;
import io.github.piotr_janczukowicz.http.HttpUserAgents;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProvider;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import io.github.piotr_janczukowicz.http.transport.HttpTransports;
import io.github.piotr_janczukowicz.http.transport.RetryingHttpTransport;

/**
 * Creates {@link GitLabClient}s. Every client owns its transport, which is closed with the client, and sends through
 * the same stack, outermost first: a conditional response cache, retry with rate-limit waits, pacing of requests that
 * change state (off unless the configuration sets a mutation interval), a limit on concurrent requests, and the OkHttp
 * transport.
 *
 * <p>Pacing sits above the concurrency limit, so a pause holds no slot, and below retry, so retries are paced too;
 * read-only requests, such as a GraphQL query, are never paced. The stack cannot be switched off:
 * {@link GitLabClientConfiguration} rejects a configuration that would disable rate-limit handling. Responses not read
 * with {@code stream(...)} are buffered in memory up to the transport's response size limit.
 *
 * <p><strong>Scope.</strong> The waits and blocks of the retry layer and the cached responses are kept per stack and
 * per credential: a limit or a cached copy of one credential never applies to another, and requests without credentials
 * share one anonymous bucket per origin. A client is thread-safe and meant to be shared, so create one per credential
 * and close it when done. The {@code Sudo} header keys the cache as well, so an administrator's responses for different
 * users are never mixed.
 */
public final class GitLabClients {

    private static final String CONFIGURATION_PARAMETER = "configuration";

    private GitLabClients() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * A client for gitlab.com with every default.
     *
     * @param auth source of the credentials, such as {@code GitLabAuthenticationProviders.personalToken(token)}
     * @param userAgent the {@code User-Agent} of every request, such as {@code my-app/1.0}
     * @return the client; close it when the application is done with it
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if {@code userAgent} is blank or not visible ASCII
     */
    public static GitLabClient create(final AuthenticationProvider auth, final String userAgent) {
        return create(auth, userAgent, GitLabClientConfiguration.defaults());
    }

    /**
     * A client for the instance that {@code configuration} names.
     *
     * @param auth source of the credentials, such as {@code GitLabAuthenticationProviders.personalToken(token)}
     * @param userAgent the {@code User-Agent} of every request, such as {@code my-app/1.0}
     * @param configuration the settings
     * @return the client; close it when the application is done with it
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if {@code userAgent} is blank or not visible ASCII
     * @throws IllegalStateException if the base URI is plain {@code http} to a remote host and the configuration does
     *     not allow that
     */
    public static GitLabClient create(
            final AuthenticationProvider auth, final String userAgent, final GitLabClientConfiguration configuration) {
        requireNonNull(auth, "auth");
        HttpUserAgents.requireValid(userAgent);
        requireNonNull(configuration, CONFIGURATION_PARAMETER);
        final HttpTransport okHttp =
                HttpTransports.create(configuration.settings().transport());
        return ClientStacks.assemble(okHttp, auth, userAgent, configuration, RetryingHttpTransport::new)
                .build();
    }
}
