package io.github.piotr_janczukowicz.gitlab.client.ratelimit;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireAtLeast;
import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;
import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNotBlank;

import java.io.Serial;
import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;

/**
 * The quota that a GitLab response reports, from its {@code RateLimit-*} headers (<a
 * href="https://docs.gitlab.com/administration/settings/user_and_ip_rate_limits/">user and IP rate limits</a>). GitLab
 * shows only the most restrictive throttle, named by {@code name}, and application limits such as issue creation do not
 * appear in it at all, so quota left here does not promise that a request is accepted. The window is not stated:
 * GitLab's period can differ from a minute, so read the end of the window from {@code resetAt}.
 *
 * @param name name of the throttle that the figures belong to, such as {@code throttle_authenticated_api}, or
 *     {@value #UNKNOWN_NAME} if the response did not name it
 * @param limit the requests the client may send in the window
 * @param remaining the requests left in the window
 * @param resetAt when the quota is restored
 * @param observedAt when the response was received
 */
public record GitLabRateLimitSnapshot(String name, int limit, int remaining, Instant resetAt, Instant observedAt)
        implements Serializable {

    /**
     * Name of a response that carries quota headers but no {@code RateLimit-Name}. It is a name of its own, so that
     * such a response is told apart from the quota of a named throttle.
     */
    public static final String UNKNOWN_NAME = "unknown";

    @Serial
    private static final long serialVersionUID = 1L;

    public GitLabRateLimitSnapshot {
        requireNotBlank(name, "name");
        requireAtLeast(limit, 0, "limit");
        requireAtLeast(remaining, 0, "remaining");
        requireNonNull(resetAt, "resetAt");
        requireNonNull(observedAt, "observedAt");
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
