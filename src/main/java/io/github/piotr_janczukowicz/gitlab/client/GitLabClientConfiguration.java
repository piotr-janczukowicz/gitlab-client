package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.client.internal.GitLabApiBase;
import io.github.piotr_janczukowicz.gitlab.client.internal.GitLabCredentialHeaders;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitListener;
import io.github.piotr_janczukowicz.http.client.ServiceClientSettings;
import io.github.piotr_janczukowicz.http.client.internal.ClientSettings;
import java.net.URI;
import java.time.Duration;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

/**
 * Settings of a {@link GitLabClient}: the settings every service client shares, and the rate-limit listener, flavor and
 * tier of a GitLab instance. Build one with {@link #builder()}; {@link #defaults()} targets gitlab.com.
 *
 * <p>The base URI of the shared settings is the root of the instance, such as {@code https://gitlab.com} or
 * {@code https://example.com/gitlab}; the client appends {@code /api/v4}, and a root that already ends in
 * {@code /api/v4} is accepted and kept as given. Defaults: up to 100 requests in flight and 60 seconds of waiting for a
 * slot, no pause between mutations, because GitLab documents no minimum, and the defaults of
 * {@link ServiceClientSettings} for the rest.
 *
 * <p>The constructor refuses a {@code null} {@code settings} with a {@link NullPointerException}. It then refuses, with
 * an {@link IllegalArgumentException} and in this order, a base URI that is not an absolute {@code http} or
 * {@code https} instance root with a host Java can parse and without user info, a query or a fragment; default headers
 * that set {@code Authorization}, {@code PRIVATE-TOKEN} or {@code JOB-TOKEN}, which
 * {@link GitLabAuthenticationProviders} send; and a tier for gitlab.com, that is when the flavor, set or implied by the
 * base URI, is {@link GitLabFlavor#GITLAB_COM}.
 *
 * @param settings the shared settings of the client
 * @param rateLimitListener listener of the rate-limit quota that responses report, or {@code null} for none
 * @param flavor the flavor of the instance, or {@code null} to derive it from the base URI
 * @param tier the subscription tier of the instance, or {@code null} if it is not known, in which case no operation is
 *     refused for its tier
 */
public record GitLabClientConfiguration(
        ServiceClientSettings settings,
        @Nullable GitLabRateLimitListener rateLimitListener,
        @Nullable GitLabFlavor flavor,
        @Nullable GitLabTier tier) {

    /** The root of gitlab.com, the instance a configuration targets unless it names another. */
    public static final URI DEFAULT_BASE_URI = URI.create("https://gitlab.com");

    private static final ServiceClientSettings.Defaults DEFAULTS =
            new ServiceClientSettings.Defaults(DEFAULT_BASE_URI, UnaryOperator.identity(), Duration.ZERO);

    private static final String CREDENTIAL_HEADER_REASON =
            "the credentials come from the authentication provider, such as GitLabAuthenticationProviders.personalToken";

    private static final String GITLAB_COM_TIER_MESSAGE =
            "a tier cannot be set for gitlab.com: a gitlab.com subscription belongs to a top-level group, so one token "
                    + "can reach groups of different tiers; set a tier only for a self-managed or Dedicated instance";

    public GitLabClientConfiguration {
        requireNonNull(settings, "settings");
        final GitLabApiBase base = GitLabApiBase.of(settings.baseUri());
        ClientSettings.requireNoHeaders(settings, GitLabCredentialHeaders.NAMES, CREDENTIAL_HEADER_REASON);
        if (tier != null && (flavor != null ? flavor : base.impliedFlavor()) == GitLabFlavor.GITLAB_COM) {
            throw new IllegalArgumentException(GITLAB_COM_TIER_MESSAGE);
        }
    }

    /**
     * A configuration with every default, targeting gitlab.com.
     *
     * @return the default configuration
     */
    public static GitLabClientConfiguration defaults() {
        return builder().build();
    }

    /**
     * Starts a configuration with every default, targeting gitlab.com.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /** Collects the settings of a {@link GitLabClientConfiguration}; {@link #build()} checks them. */
    public static final class Builder {

        private ServiceClientSettings.Builder settings = ServiceClientSettings.builder(DEFAULTS);
        private @Nullable GitLabRateLimitListener rateLimitListener;
        private @Nullable GitLabFlavor flavor;
        private @Nullable GitLabTier tier;

        private Builder() {}

        /**
         * Changes the shared settings, such as the instance root, the default headers or the transport. The customiser
         * is applied at once to the settings builder this builder holds, so the changes of several calls add up. The
         * customiser receives the builder that already holds the GitLab presets; a customiser that returns a fresh
         * builder drops them.
         *
         * @param customiser changes the builder it is given and returns the builder to keep
         * @return this builder
         * @throws NullPointerException if {@code customiser} or the builder it returns is {@code null}
         */
        public Builder settings(final UnaryOperator<ServiceClientSettings.Builder> customiser) {
            this.settings =
                    requireNonNull(requireNonNull(customiser, "customiser").apply(settings), "customised settings");
            return this;
        }

        /**
         * Listener of the rate-limit quota that responses report, called for every response that carries one.
         *
         * @param listener the listener, or {@code null} for none
         * @return this builder
         */
        public Builder rateLimitListener(final @Nullable GitLabRateLimitListener listener) {
            this.rateLimitListener = listener;
            return this;
        }

        /**
         * The flavor of the instance, for one that the base URI does not reveal, such as GitLab Dedicated.
         *
         * @param flavor the flavor, or {@code null} to derive it from the base URI
         * @return this builder
         */
        public Builder flavor(final @Nullable GitLabFlavor flavor) {
            this.flavor = flavor;
            return this;
        }

        /**
         * The subscription tier of the instance.
         *
         * @param tier the tier, or {@code null} if it is not known
         * @return this builder
         */
        public Builder tier(final @Nullable GitLabTier tier) {
            this.tier = tier;
            return this;
        }

        /**
         * Builds and checks the configuration.
         *
         * @return the configuration
         * @throws NullPointerException if the transport customiser returns {@code null}
         * @throws IllegalArgumentException if a check of the shared settings fails (see {@link ServiceClientSettings}),
         *     or a check of the configuration fails (see {@link GitLabClientConfiguration})
         */
        public GitLabClientConfiguration build() {
            return new GitLabClientConfiguration(settings.build(), rateLimitListener, flavor, tier);
        }
    }
}
