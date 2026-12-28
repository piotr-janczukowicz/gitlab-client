package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.gitlab.client.GitLabClient;
import io.github.piotr_janczukowicz.gitlab.client.GitLabClientConfiguration;
import io.github.piotr_janczukowicz.gitlab.client.GitLabFlavor;
import io.github.piotr_janczukowicz.gitlab.client.GitLabTier;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitListener;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitSnapshot;
import io.github.piotr_janczukowicz.http.HttpHeaderNames;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.HttpUserAgents;
import io.github.piotr_janczukowicz.http.client.HttpClient;
import io.github.piotr_janczukowicz.http.client.ServiceClientSettings;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProvider;
import io.github.piotr_janczukowicz.http.client.internal.ClientBuilds;
import io.github.piotr_janczukowicz.http.client.internal.RateLimitTracker;
import io.github.piotr_janczukowicz.http.client.internal.ServiceClient;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import java.time.Clock;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * The {@link GitLabClient} over a {@link HttpClient}: it resolves request paths against the API root of the instance,
 * lets a {@code POST} reach the GraphQL endpoint of the same instance, and sends {@code Accept} and {@code User-Agent}
 * with every request. Create it through {@link io.github.piotr_janczukowicz.gitlab.client.GitLabClients}; this type is
 * not part of the supported API.
 */
public final class DefaultGitLabClient extends ServiceClient<GitLabRateLimitSnapshot> implements GitLabClient {

    // A response depends on the representation that Accept asks for, and on the user that an administrator acts as
    // with Sudo: both key the cache, so that one user's response is never replayed for another.
    static final ServiceClient.Profile<GitLabRateLimitSnapshot> PROFILE = new ServiceClient.Profile<>(
            "GitLab",
            GitLabCredentialHeaders.NAMES,
            Set.of(HttpHeaderNames.ACCEPT, GitLabHeaders.SUDO),
            GitLabRateLimitReading.INSTANCE,
            GitLabRateLimitReading::read,
            headers -> {});

    private static final String DEFAULT_ACCEPT = "application/json";

    private final GitLabFlavor flavor;
    private final @Nullable GitLabTier tier;
    private final boolean jobTokenCredential;

    private DefaultGitLabClient(
            final HttpClient.Builder http,
            final GitLabClientConfiguration configuration,
            final GitLabFlavor flavor,
            final RateLimitTracker<GitLabRateLimitSnapshot> rateLimits,
            final boolean jobTokenCredential) {
        super(http, configuration.settings().pagination(), rateLimits);
        this.jobTokenCredential = jobTokenCredential;
        this.flavor = flavor;
        this.tier = configuration.tier();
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
            final ServiceClientSettings settings = configuration.settings();
            final GitLabApiBase apiBase = GitLabApiBase.of(settings.baseUri());
            final GitLabFlavor configured = configuration.flavor();
            final GitLabFlavor flavor = configured != null ? configured : apiBase.impliedFlavor();
            return ClientBuilds.build(
                    transport,
                    PROFILE.vendor(),
                    settings.baseUri(),
                    settings.allowInsecureHttp(),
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
            final GitLabTier tier = configuration.tier();
            return "flavor " + flavor + ", tier " + (tier != null ? tier.toString() : "none");
        }

        private DefaultGitLabClient construct(
                final String agent, final GitLabApiBase apiBase, final GitLabFlavor flavor) {
            final GitLabRateLimitListener listener = configuration.rateLimitListener();
            final RateLimitTracker<GitLabRateLimitSnapshot> rateLimits =
                    tracker(PROFILE, clock, listener == null ? null : listener::onRateLimit);
            final HttpClient.Builder http = http(
                    transport,
                    apiBase.apiUri(),
                    defaultHeaders(
                            DEFAULT_ACCEPT,
                            agent,
                            HttpHeaders.empty(),
                            configuration.settings().defaultHeaders()),
                    apiBase.originGuard(),
                    new GitLabErrors(clock),
                    auth,
                    PROFILE,
                    rateLimits,
                    configuration.settings().callObserver());
            return new DefaultGitLabClient(
                    http,
                    configuration,
                    flavor,
                    rateLimits,
                    GitLabHeaders.JOB_TOKEN.equalsIgnoreCase(auth.credentialHeaderName()));
        }
    }
}
