package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.GitLabErrorBody;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabApiException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabForbiddenException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabNotFoundException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabRateLimitException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabUnauthorizedException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabValidationError;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabValidationException;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitSnapshot;
import io.github.piotr_janczukowicz.gitlab.json.GitLabJsonCodecs;
import io.github.piotr_janczukowicz.http.HttpErrorBodies;
import io.github.piotr_janczukowicz.http.HttpMethod;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.client.internal.ErrorBodyReader;
import io.github.piotr_janczukowicz.http.client.internal.ErrorBodyReader.ErrorBody;
import io.github.piotr_janczukowicz.json.JsonCodec;
import io.github.piotr_janczukowicz.util.DateTimeUtils;
import io.github.piotr_janczukowicz.util.ListUtils;
import io.github.piotr_janczukowicz.util.StringUtils;
import io.github.piotr_janczukowicz.util.ValidationUtils;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Turns a failed GitLab response into the exception of its status. The status decides the type and never the message,
 * which GitLab may reword. The body only supplies the message, the fields at fault, and the raw text.
 *
 * <p>The statuses are those of <a href="https://docs.gitlab.com/api/rest/troubleshooting/">troubleshooting</a>:
 * validation failures are a 400 whose {@code message} maps fields to their messages, so a 400 with such a map, and a
 * 422, are {@link GitLabValidationException}; a 400 for a missing attribute has a text message and stays a plain
 * {@link GitLabApiException}.
 */
final class GitLabErrors {

    private static final JsonCodec CODEC = GitLabJsonCodecs.defaults();

    private static final int BAD_REQUEST = 400;
    private static final int UNAUTHORIZED = 401;
    private static final int FORBIDDEN = 403;
    private static final int NOT_FOUND = 404;
    private static final int UNPROCESSABLE = 422;
    private static final int TOO_MANY_REQUESTS = 429;

    private GitLabErrors() {
        throw new UnsupportedOperationException("Utility class");
    }

    static GitLabApiException toException(
            final HttpMethod method, final HttpResponse response, final URI requestUri, final Clock clock) {
        requireNonNull(method, "method");
        requireNonNull(response, "response");
        requireNonNull(requestUri, "requestUri");
        requireNonNull(clock, "clock");

        final int status = response.statusCode();
        final ErrorBody<GitLabErrorBody> read = ErrorBodyReader.read(response, CODEC, GitLabErrorBody.class, "GitLab");
        final GitLabErrorBody body = read.body();
        final ParsedError parsed = body == null
                ? new ParsedError(read.fallbackMessage(), List.of(), read.rawBody())
                : fromBody(body, read.fallbackMessage(), read.rawBody());
        final Failure failure = new Failure(response, parsed, method, requestUri, clock);
        return switch (status) {
            case UNAUTHORIZED -> failure.unauthorized();
            case FORBIDDEN -> failure.forbidden();
            case NOT_FOUND -> failure.notFound();
            case TOO_MANY_REQUESTS -> failure.rateLimited();
            case UNPROCESSABLE -> failure.invalid();
            case BAD_REQUEST -> parsed.errors().isEmpty() ? failure.generic() : failure.invalid();
            default -> failure.generic();
        };
    }

    private static ParsedError fromBody(
            final GitLabErrorBody body, final String fallbackMessage, final @Nullable String rawBody) {
        final List<GitLabValidationError> errors = body.fieldErrors().stream()
                .map(field -> new GitLabValidationError(
                        HttpErrorBodies.scrubbed(field.field()),
                        field.messages().stream().map(HttpErrorBodies::scrubbed).toList()))
                .toList();
        return new ParsedError(HttpErrorBodies.scrubbed(messageOf(body, errors, fallbackMessage)), errors, rawBody);
    }

    private static String messageOf(
            final GitLabErrorBody body, final List<GitLabValidationError> errors, final String fallbackMessage) {
        final String message = body.message();
        if (message != null && !StringUtils.isBlank(message)) {
            return message;
        }
        if (!errors.isEmpty()) {
            return errors.stream().map(GitLabErrors::describe).collect(Collectors.joining("; "));
        }
        final String description = body.errorDescription();
        if (description != null && !StringUtils.isBlank(description)) {
            return description;
        }
        final String error = body.error();
        return error == null || StringUtils.isBlank(error) ? fallbackMessage : error;
    }

    private static String describe(final GitLabValidationError error) {
        return error.field() + " " + String.join(", ", error.messages());
    }

    private record ParsedError(
            String message,
            List<GitLabValidationError> errors,
            @Nullable String rawBody) {

        ParsedError {
            requireNonNull(message, "message");
            errors = ListUtils.copyOf(errors, "errors");
        }
    }

    private record Failure(HttpResponse response, ParsedError parsed, HttpMethod method, URI uri, Clock clock) {

        GitLabApiException generic() {
            return new GitLabApiException(
                    response.statusCode(), parsed.message(), parsed.rawBody(), response.headers(), method, uri);
        }

        GitLabApiException unauthorized() {
            return new GitLabUnauthorizedException(
                    response.statusCode(), parsed.message(), parsed.rawBody(), response.headers(), method, uri);
        }

        GitLabApiException forbidden() {
            return new GitLabForbiddenException(
                    response.statusCode(), parsed.message(), parsed.rawBody(), response.headers(), method, uri);
        }

        GitLabApiException notFound() {
            return new GitLabNotFoundException(
                    response.statusCode(), parsed.message(), parsed.rawBody(), response.headers(), method, uri);
        }

        GitLabApiException rateLimited() {
            final Instant now = clock.instant();
            final GitLabRateLimitSnapshot rateLimit =
                    GitLabRateLimitSnapshot.from(response.headers(), now).orElse(null);
            final String limitName = rateLimit == null || GitLabRateLimitSnapshot.UNKNOWN_NAME.equals(rateLimit.name())
                    ? null
                    : rateLimit.name();
            return new GitLabRateLimitException(
                    response.statusCode(),
                    parsed.message(),
                    parsed.rawBody(),
                    rateLimit,
                    retryAt(now, rateLimit),
                    limitName,
                    response.headers(),
                    method,
                    uri);
        }

        GitLabApiException invalid() {
            return new GitLabValidationException(
                    response.statusCode(),
                    parsed.message(),
                    parsed.rawBody(),
                    parsed.errors(),
                    response.headers(),
                    method,
                    uri);
        }

        private @Nullable Instant retryAt(final Instant now, final @Nullable GitLabRateLimitSnapshot rateLimit) {
            return response.retryAfter(clock)
                    .filter(ValidationUtils::isPositive)
                    .flatMap(delay -> DateTimeUtils.tryPlus(now, delay))
                    .orElseGet(() -> rateLimit == null ? null : rateLimit.resetAt());
        }
    }
}
