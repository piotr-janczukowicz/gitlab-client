package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitSnapshot;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.client.internal.RateLimitHeaders;
import io.github.piotr_janczukowicz.http.client.internal.RateLimitTracker;
import io.github.piotr_janczukowicz.util.StringUtils;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads the quota that a GitLab response reports. GitLab shows only the most restrictive throttle in the headers of a
 * response, so the figures of two responses can belong to different throttles, and the one that was received last is
 * the one that matters now.
 */
final class GitLabRateLimitReading implements RateLimitTracker.Reader<GitLabRateLimitSnapshot> {

    static final GitLabRateLimitReading INSTANCE = new GitLabRateLimitReading();

    private GitLabRateLimitReading() {}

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

    /**
     * Reads the quota of a response.
     *
     * @param headers headers of the response
     * @param observedAt when the response was received
     * @return the quota, or empty if the response lacks {@code RateLimit-Limit}, {@code RateLimit-Remaining} or
     *     {@code RateLimit-Reset}, or one of them is not a usable number
     * @throws NullPointerException if an argument is {@code null}
     */
    static Optional<GitLabRateLimitSnapshot> read(final HttpHeaders headers, final Instant observedAt) {
        requireNonNull(headers, "headers");
        requireNonNull(observedAt, "observedAt");
        final Optional<RateLimitHeaders> quota = RateLimitHeaders.read(
                headers,
                GitLabHeaders.RATE_LIMIT_LIMIT,
                GitLabHeaders.RATE_LIMIT_REMAINING,
                GitLabHeaders.RATE_LIMIT_RESET);
        if (quota.isEmpty()) {
            return Optional.empty();
        }
        final String name = Objects.requireNonNullElse(
                StringUtils.stripToNull(
                        headers.get(GitLabHeaders.RATE_LIMIT_NAME).orElse(null)),
                GitLabRateLimitSnapshot.UNKNOWN_NAME);
        return Optional.of(new GitLabRateLimitSnapshot(
                name, quota.get().limit(), quota.get().remaining(), quota.get().resetAt(), observedAt));
    }
}
