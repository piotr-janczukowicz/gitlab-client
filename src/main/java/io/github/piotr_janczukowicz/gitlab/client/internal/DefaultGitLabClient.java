package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.http.HttpHeaderNames.ACCEPT;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.USER_AGENT;
import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.gitlab.client.GitLabClient;
import io.github.piotr_janczukowicz.gitlab.client.GitLabClientConfiguration;
import io.github.piotr_janczukowicz.gitlab.client.GitLabFlavor;
import io.github.piotr_janczukowicz.gitlab.client.GitLabTier;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitListener;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitSnapshot;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.HttpUserAgents;
import io.github.piotr_janczukowicz.http.client.HttpClient;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProvider;
import io.github.piotr_janczukowicz.http.client.internal.ClientBuilds;
import io.github.piotr_janczukowicz.http.client.internal.RateLimitTracker;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import io.github.piotr_janczukowicz.pagination.PaginationConfiguration;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The {@link GitLabClient} over a {@link HttpClient}: it resolves request paths against the API root of the instance,
 * lets a {@code POST} reach the GraphQL endpoint of the same instance, and sends {@code Accept} and {@code User-Agent}
 * with every request. Create it through {@link io.github.piotr_janczukowicz.gitlab.client.GitLabClients}; this type is
 * not part of the supported API.
 */
public final class DefaultGitLabClient extends HttpClient implements GitLabClient {

    private static final String DEFAULT_ACCEPT = "application/json";

    private final PaginationConfiguration pagination;
    private final GitLabFlavor flavor;
    private final @Nullable GitLabTier tier;
    private final RateLimitTracker<GitLabRateLimitSnapshot> rateLimits;
    private final boolean jobTokenCredential;

    private DefaultGitLabClient(
            final HttpClient.Builder http,
            final GitLabClientConfiguration configuration,
            final GitLabFlavor flavor,
            final RateLimitTracker<GitLabRateLimitSnapshot> rateLimits,
            final boolean jobTokenCredential) {
        super(http);
        this.jobTokenCredential = jobTokenCredential;
        this.rateLimits = rateLimits;
        this.pagination = configuration.pagination();
        this.flavor = flavor;
        this.tier = configuration.tier().orElse(null);
    }

    /**
     * Starts a client.
     *
     * @param transport the transport stack the client sends through; the client closes it
     * @param configuration the settings
     * @param auth source of the credentials
     * @return a builder that still needs the user agent
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Builder builder(
            final HttpTransport transport,
            final GitLabClientConfiguration configuration,
            final AuthenticationProvider auth) {
        return new Builder(transport, configuration, auth);
    }

    /**
     * Whether the credentials of a client are a CI/CD job token, which GitLab accepts for specific REST endpoints only.
     *
     * @param client the client to inspect
     * @return {@code true} if its requests carry the {@code JOB-TOKEN} header
     */
    public static boolean usesJobToken(final GitLabClient client) {
        return ((DefaultGitLabClient) client).jobTokenCredential;
    }

    @Override
    public GitLabFlavor flavor() {
        return flavor;
    }

    @Override
    public Optional<GitLabTier> tier() {
        return Optional.ofNullable(tier);
    }

    @Override
    public Optional<GitLabRateLimitSnapshot> lastRateLimit() {
        return rateLimits.last();
    }

    @Override
    public Optional<GitLabRateLimitSnapshot> lastRateLimit(final String name) {
        return rateLimits.last(name);
    }

    @Override
    public Map<String, GitLabRateLimitSnapshot> lastRateLimits() {
        return rateLimits.all();
    }

    @Override
    public PaginationConfiguration pagination() {
        return pagination;
    }

    /** Builds a {@link DefaultGitLabClient} over a transport stack, with the settings of a configuration. */
    public static final class Builder {

        private final HttpTransport transport;
        private final GitLabClientConfiguration configuration;
        private final AuthenticationProvider auth;
        private @Nullable String userAgent;
        private Clock clock = Clock.systemUTC();

        private Builder(
                final HttpTransport transport,
                final GitLabClientConfiguration configuration,
                final AuthenticationProvider auth) {
            this.transport = requireNonNull(transport, "transport");
            this.configuration = requireNonNull(configuration, "configuration");
            this.auth = requireNonNull(auth, "auth");
        }

        /**
         * The {@code User-Agent} of every request.
         *
         * @param userAgent the value; visible ASCII only, not blank
         * @return this builder
         * @throws NullPointerException if {@code userAgent} is {@code null}
         * @throws IllegalArgumentException if it is blank or holds a character that is not visible ASCII
         */
        public Builder userAgent(final String userAgent) {
            this.userAgent = HttpUserAgents.requireValid(userAgent);
            return this;
        }

        /**
         * Builds the client. If that fails, the transport is closed, because no client owns it yet.
         *
         * @return the client
         * @throws NullPointerException if no user agent was set
         * @throws IllegalStateException if the base URI is plain {@code http} to a remote host and that is not allowed
         */
        public DefaultGitLabClient build() {
            final GitLabApiBase apiBase = GitLabApiBase.of(configuration.baseUri());
            final GitLabFlavor flavor = configuration.flavor().orElseGet(apiBase::impliedFlavor);
            return ClientBuilds.build(
                    transport,
                    "GitLab",
                    configuration.baseUri(),
                    configuration.allowInsecureHttp(),
                    userAgent,
                    () -> describe(flavor),
                    agent -> construct(agent, apiBase, flavor));
        }

        /**
         * Clock that stamps the rate-limit quota of each response, see {@link GitLabClient#lastRateLimit()}. Defaults
         * to {@link Clock#systemUTC()}.
         *
         * @param clock clock that stamps each observed quota
         * @return this builder
         * @throws NullPointerException if {@code clock} is {@code null}
         */
        Builder clock(final Clock clock) {
            this.clock = requireNonNull(clock, "clock");
            return this;
        }

        private String describe(final GitLabFlavor flavor) {
            return "flavor " + flavor + ", tier "
                    + configuration.tier().map(GitLabTier::toString).orElse("none");
        }

        private DefaultGitLabClient construct(
                final String agent, final GitLabApiBase apiBase, final GitLabFlavor flavor) {
            final GitLabRateLimitListener listener = configuration.rateLimitListener();
            final RateLimitTracker<GitLabRateLimitSnapshot> rateLimits = new RateLimitTracker<>(
                    GitLabRateLimitReading.INSTANCE,
                    GitLabRateLimitReading::read,
                    clock,
                    listener == null ? null : listener::onRateLimit);
            final HttpClient.Builder http = ClientBuilds.http(
                    transport,
                    apiBase.apiUri(),
                    headers(agent),
                    apiBase.originGuard(),
                    new GitLabErrorMapper(clock),
                    auth,
                    GitLabCredentialHeaders.NAMES,
                    rateLimits::observe,
                    configuration.callObserver());
            return new DefaultGitLabClient(
                    http,
                    configuration,
                    flavor,
                    rateLimits,
                    GitLabHeaders.JOB_TOKEN.equalsIgnoreCase(auth.credentialHeaderName()));
        }

        private HttpHeaders headers(final String agent) {
            return HttpHeaders.of(ACCEPT, DEFAULT_ACCEPT, USER_AGENT, agent).merge(configuration.defaultHeaders());
        }
    }
}
