package io.github.piotr_janczukowicz.gitlab.client.ratelimit;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireAtLeast;
import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;
import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNotBlank;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.client.internal.RateLimitHeaders;
import io.github.piotr_janczukowicz.util.StringUtils;
import java.io.Serial;
import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * The quota that a GitLab response reports, from its {@code RateLimit-*} headers (<a
 * href="https://docs.gitlab.com/administration/settings/user_and_ip_rate_limits/">user and IP rate limits</a>). GitLab
 * shows only the most restrictive throttle, named by {@code name}, and application limits such as issue creation do not
 * appear in it at all, so quota left here does not promise that a request is accepted. The window is not stated:
 * GitLab's period can differ from a minute, so read the end of the window from {@code resetAt}.
 *
 * @param limit the requests the client may send in the window
 * @param remaining the requests left in the window
 * @param resetAt when the quota is restored
 * @param name name of the throttle that the figures belong to, such as {@code throttle_authenticated_api}, or
 *     {@value #UNKNOWN_NAME} if the response did not name it
 * @param observedAt when the response was received
 */
public record GitLabRateLimitSnapshot(int limit, int remaining, Instant resetAt, String name, Instant observedAt)
        implements Serializable {

    /**
     * Name of a response that carries quota headers but no {@code RateLimit-Name}. It is a name of its own, so that
     * such a response is told apart from the quota of a named throttle.
     */
    public static final String UNKNOWN_NAME = "unknown";

    @Serial
    private static final long serialVersionUID = 1L;

    public GitLabRateLimitSnapshot {
        requireAtLeast(limit, 0, "limit");
        requireAtLeast(remaining, 0, "remaining");
        requireNonNull(resetAt, "resetAt");
        requireNotBlank(name, "name");
        requireNonNull(observedAt, "observedAt");
    }

    /**
     * Reads the quota of a response.
     *
     * @param headers headers of the response
     * @param observedAt when the response was received
     * @return the quota, or empty if the response lacks {@code RateLimit-Limit}, {@code RateLimit-Remaining} or
     *     {@code RateLimit-Reset}, or one of them is not a usable number; GitLab leaves them out of some responses
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Optional<GitLabRateLimitSnapshot> from(final HttpHeaders headers, final Instant observedAt) {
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
                UNKNOWN_NAME);
        return Optional.of(new GitLabRateLimitSnapshot(
                quota.get().limit(), quota.get().remaining(), quota.get().resetAt(), name, observedAt));
    }

    /**
     * Whether nothing is left in the window.
     *
     * @return {@code true} if {@code remaining} is zero
     */
    public boolean isExhausted() {
        return remaining == 0;
    }

    /**
     * Time until the quota is restored.
     *
     * @param now the current time
     * @return the time left, or zero if the reset has passed
     * @throws NullPointerException if {@code now} is {@code null}
     */
    public Duration untilReset(final Instant now) {
        requireNonNull(now, "now");
        final Duration left = Duration.between(now, resetAt);
        return left.isNegative() ? Duration.ZERO : left;
    }
}
