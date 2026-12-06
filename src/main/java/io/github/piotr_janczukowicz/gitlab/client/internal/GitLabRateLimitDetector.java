package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.http.HttpRequest;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.HttpStatus;
import io.github.piotr_janczukowicz.http.client.internal.RateLimitHeaders;
import io.github.piotr_janczukowicz.http.transport.RateLimitDetector;
import io.github.piotr_janczukowicz.http.transport.RateLimitSignal;
import io.github.piotr_janczukowicz.util.DateTimeUtils;
import io.github.piotr_janczukowicz.util.ValidationUtils;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Tells the retry layer when GitLab rate-limited a request, from the documented rules (<a
 * href="https://docs.gitlab.com/user/gitlab_com/rate_limits/">GitLab.com rate limits</a>, <a
 * href="https://docs.gitlab.com/administration/settings/user_and_ip_rate_limits/">user and IP rate limits</a>).
 *
 * <ul>
 *   <li>A response is rate-limited when its status is 429, never because of its text: the body is configurable, and no
 *       other status is a rate limit, so a 403 is never one.
 *   <li>{@code Retry-After}, the seconds left until the quota is restored, is the wait that the server asks for. When
 *       it is missing or not a positive number, the retry layer waits its own default and doubles it per limit.
 *   <li>When {@code RateLimit-Remaining} is zero and {@code RateLimit-Name} is absent or names a general throttle
 *       ({@code throttle_authenticated_api}, {@code throttle_unauthenticated_api}, {@code throttle_authenticated_web},
 *       {@code throttle_unauthenticated_web}), the limit holds back every request of the credential until
 *       {@code RateLimit-Reset}, a Unix time.
 *   <li>When {@code RateLimit-Remaining} is zero and the name is any other throttle, such as the Files API, packages,
 *       Git LFS, deprecated API or protected paths throttles, the throttle covers only some endpoints: it holds back
 *       only requests with the same method and path until the reset, and a success that uses it up holds nothing back.
 *   <li>Otherwise the 429 is an application limit, such as issue creation, that the headers do not describe, and they
 *       say nothing about when it ends. It holds back only requests with the same method and path, so a limit of a day
 *       on creating projects does not stop reads. A reset time that belongs to another throttle is not used.
 *   <li>A successful response from a general throttle with {@code RateLimit-Remaining} zero and a reset still ahead
 *       holds the next requests of the credential until the reset, as GitLab advises to slow down before the quota is
 *       used up.
 * </ul>
 */
enum GitLabRateLimitDetector implements RateLimitDetector {
    INSTANCE;

    private static final String RESPONSE_PARAMETER = "response";
    private static final String REQUEST_PARAMETER = "request";
    private static final String CLOCK_PARAMETER = "clock";
    private static final Set<String> GENERAL_THROTTLES = Set.of(
            "throttle_authenticated_api",
            "throttle_unauthenticated_api",
            "throttle_authenticated_web",
            "throttle_unauthenticated_web");

    @Override
    public Optional<RateLimitSignal> detect(final HttpResponse response, final Clock clock) {
        requireNonNull(response, RESPONSE_PARAMETER);
        requireNonNull(clock, CLOCK_PARAMETER);
        return signal(response, clock, null);
    }

    @Override
    public Optional<RateLimitSignal> detect(final HttpResponse response, final HttpRequest request, final Clock clock) {
        requireNonNull(response, RESPONSE_PARAMETER);
        requireNonNull(request, REQUEST_PARAMETER);
        requireNonNull(clock, CLOCK_PARAMETER);
        return signal(response, clock, bucketOf(request));
    }

    @Override
    public Optional<RateLimitSignal> detectSpent(
            final HttpResponse response, final HttpRequest request, final Clock clock) {
        requireNonNull(response, RESPONSE_PARAMETER);
        requireNonNull(request, REQUEST_PARAMETER);
        requireNonNull(clock, CLOCK_PARAMETER);
        if (!isGeneral(response)) {
            return Optional.empty();
        }
        return RateLimitHeaders.spentReset(
                        response, clock, GitLabHeaders.RATE_LIMIT_REMAINING, GitLabHeaders.RATE_LIMIT_RESET)
                .map(resetAt -> new RateLimitSignal(null, resetAt, null));
    }

    /**
     * The quota that a request counts against when GitLab names none: requests with the same method and path.
     *
     * @param request the request
     * @return the method and the path, without the query
     */
    @Override
    public String bucketOf(final HttpRequest request) {
        requireNonNull(request, REQUEST_PARAMETER);
        return request.method().name() + " " + request.encodedPath();
    }

    /**
     * The earliest moment GitLab can be expected to accept a request again after a rejected response: the later of
     * {@code Retry-After} counted from the moment of receipt and, when the quota is spent, the reset time moved onto
     * the local clock by the difference between it and the {@code Date} of the response. It is a minimum, so a caller
     * that retries at that moment should add a margin. The retry layer and the gate hold back until the same moment
     * what the throttle covers: the credential for a general throttle, otherwise only the method and path.
     *
     * @param response the rejected response
     * @param clock local clock
     * @return the moment, or empty if the response names none
     * @throws NullPointerException if an argument is {@code null}
     */
    static Optional<Instant> retryAt(final HttpResponse response, final Clock clock) {
        requireNonNull(response, RESPONSE_PARAMETER);
        requireNonNull(clock, CLOCK_PARAMETER);
        final Instant now = clock.instant();
        final Optional<Instant> afterWait =
                retryAfter(response, clock).flatMap(delay -> DateTimeUtils.tryPlus(now, delay));
        if (isExhausted(response)) {
            final Optional<Instant> afterReset = afterReset(response, clock, now);
            if (afterWait.isEmpty() || afterReset.isEmpty()) {
                return afterWait.or(() -> afterReset);
            }
            return afterWait.get().isAfter(afterReset.get()) ? afterWait : afterReset;
        }
        return afterWait;
    }

    private static Optional<Instant> afterReset(final HttpResponse response, final Clock clock, final Instant now) {
        final Duration skew = Duration.between(serverNow(response, clock), now);
        return response.headers().getEpochSecond(GitLabHeaders.RATE_LIMIT_RESET).map(resetAt -> resetAt.plus(skew));
    }

    private static Optional<RateLimitSignal> signal(
            final HttpResponse response, final Clock clock, final @Nullable String scopedBucket) {
        if (!response.hasStatus(HttpStatus.TOO_MANY_REQUESTS)) {
            return Optional.empty();
        }
        final Duration retryAfter = retryAfter(response, clock).orElse(null);
        if (isExhausted(response)) {
            final Instant resetAt = resetAfter(response, clock).orElse(null);
            return Optional.of(new RateLimitSignal(retryAfter, resetAt, isGeneral(response) ? null : scopedBucket));
        }
        return Optional.of(new RateLimitSignal(retryAfter, null, scopedBucket));
    }

    private static Optional<Duration> retryAfter(final HttpResponse response, final Clock clock) {
        return response.retryAfter(clock).filter(ValidationUtils::isPositive);
    }

    private static boolean isGeneral(final HttpResponse response) {
        return response.header(GitLabHeaders.RATE_LIMIT_NAME)
                .map(String::strip)
                .filter(name -> !name.isEmpty())
                .map(GENERAL_THROTTLES::contains)
                .orElse(true);
    }

    private static boolean isExhausted(final HttpResponse response) {
        return RateLimitHeaders.isSpent(response.headers(), GitLabHeaders.RATE_LIMIT_REMAINING);
    }

    private static Optional<Instant> resetAfter(final HttpResponse response, final Clock clock) {
        return RateLimitHeaders.resetAfter(response, clock, GitLabHeaders.RATE_LIMIT_RESET);
    }

    private static Instant serverNow(final HttpResponse response, final Clock clock) {
        return response.serverDate().orElseGet(clock::instant);
    }
}
