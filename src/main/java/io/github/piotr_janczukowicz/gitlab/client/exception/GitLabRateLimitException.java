package io.github.piotr_janczukowicz.gitlab.client.exception;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitSnapshot;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.HttpMethod;
import io.github.piotr_janczukowicz.http.transport.RateLimitGateHeaders;
import java.io.Serial;
import java.net.URI;
import java.time.Instant;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * GitLab answered 429 and the client gave up waiting. The rate-limit headers of the answer are in {@link #headers()},
 * and what the client read from them is in {@link #rateLimit()} and {@link #retryAt()}.
 */
public final class GitLabRateLimitException extends GitLabApiException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final @Nullable GitLabRateLimitSnapshot rateLimit;

    private final @Nullable Instant retryAt;

    private final @Nullable String limitName;

    private final boolean blockedLocally;

    /**
     * Describes a failed response.
     *
     * @param message what went wrong, from the body or the status; cut to a readable length
     * @param response status, body, headers and request of the failed call
     * @param rateLimit the quota that the rate-limit headers of the response describe, or {@code null} if they are
     *     missing or unusable
     * @param retryAt when GitLab will accept a request again, or {@code null} if the response does not say
     * @param limitName the name of the throttle that refused the request, or {@code null} if the response names none
     * @throws NullPointerException if {@code response} is {@code null}
     */
    public GitLabRateLimitException(
            final String message,
            final ResponseDetails response,
            final @Nullable GitLabRateLimitSnapshot rateLimit,
            final @Nullable Instant retryAt,
            final @Nullable String limitName) {
        super(
                requireNonNull(response, "response").statusCode(),
                message,
                response.rawBody(),
                response.headers(),
                response.method(),
                response.uri());
        this.rateLimit = rateLimit;
        this.retryAt = retryAt;
        this.limitName = limitName;
        this.blockedLocally = RateLimitGateHeaders.isPresent(response.headers());
    }

    /**
     * The quota that the rate-limit headers of the response describe: the limit, what is left, when it resets and the
     * name of the throttle.
     *
     * @return the quota, or empty if the response lacks {@code RateLimit-Limit}, {@code RateLimit-Remaining} or
     *     {@code RateLimit-Reset}, or one of them is not usable
     */
    public Optional<GitLabRateLimitSnapshot> rateLimit() {
        return Optional.ofNullable(rateLimit);
    }

    /**
     * The earliest moment GitLab can be expected to accept a request again: the later of {@code Retry-After} counted
     * from the moment the response arrived and, when no request was left, the {@code RateLimit-Reset} time moved onto
     * the local clock by the difference between it and the {@code Date} of the response. A reset that belongs to a
     * throttle with requests left is not used. It is a minimum, so a caller that retries at that moment should add a
     * margin.
     *
     * @return the moment, or empty if the response names none
     */
    public Optional<Instant> retryAt() {
        return Optional.ofNullable(retryAt);
    }

    /**
     * The name of the throttle that refused the request ({@code RateLimit-Name}), such as
     * {@code throttle_authenticated_api}.
     *
     * @return the name, or empty if GitLab did not send one, whether or not the quota headers were usable
     */
    public Optional<String> limitName() {
        return Optional.ofNullable(limitName);
    }

    /**
     * Whether the client refused to send the request because an earlier response reported a limit that is still in
     * force. The rate-limit data of this exception is then that of the earlier rejection, and no request reached
     * GitLab.
     *
     * @return {@code true} if the response behind this exception was replayed by the client, {@code false} if GitLab
     *     sent it
     */
    public boolean isBlockedLocally() {
        return blockedLocally;
    }

    /**
     * What the failed response and its request were.
     *
     * @param statusCode HTTP status of the response
     * @param rawBody response body as text, or {@code null}
     * @param headers response headers; secrets in them are hidden when the exception is printed
     * @param method HTTP method of the request, or {@code null}
     * @param uri request URI, or {@code null}
     */
    public record ResponseDetails(
            int statusCode,
            @Nullable String rawBody,
            HttpHeaders headers,
            @Nullable HttpMethod method,
            @Nullable URI uri) {}
}
