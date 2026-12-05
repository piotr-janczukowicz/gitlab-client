package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitListener;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitSnapshot;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.client.internal.RateLimitTracker;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Reads the quota of every response that reports one and keeps the latest, as {@link RateLimitTracker} does. GitLab
 * shows only the most restrictive throttle in the headers of a response, so the figures of two responses can belong to
 * different throttles, and the one that was received last is the one that matters now.
 */
final class GitLabRateLimitTracker {

    private final Clock clock;
    private final RateLimitTracker<GitLabRateLimitSnapshot> quotas;

    GitLabRateLimitTracker(final @Nullable GitLabRateLimitListener listener, final Clock clock) {
        this.clock = requireNonNull(clock, "clock");
        this.quotas = new RateLimitTracker<>(new Reader(), listener == null ? null : listener::onRateLimit);
    }

    /**
     * Records the quota of a response, if its headers carry one.
     *
     * @param headers headers of the response
     */
    void observe(final HttpHeaders headers) {
        GitLabRateLimitSnapshot.from(requireNonNull(headers, "headers"), clock.instant())
                .ifPresent(quotas::observe);
    }

    Optional<GitLabRateLimitSnapshot> last() {
        return quotas.last();
    }

    Optional<GitLabRateLimitSnapshot> last(final String name) {
        return quotas.last(name);
    }

    Map<String, GitLabRateLimitSnapshot> all() {
        return quotas.all();
    }

    private static final class Reader implements RateLimitTracker.Reader<GitLabRateLimitSnapshot> {

        @Override
        public String name(final GitLabRateLimitSnapshot snapshot) {
            return snapshot.name();
        }

        @Override
        public int limit(final GitLabRateLimitSnapshot snapshot) {
            return snapshot.limit();
        }

        @Override
        public int remaining(final GitLabRateLimitSnapshot snapshot) {
            return snapshot.remaining();
        }

        @Override
        public Instant resetAt(final GitLabRateLimitSnapshot snapshot) {
            return snapshot.resetAt();
        }
    }
}
