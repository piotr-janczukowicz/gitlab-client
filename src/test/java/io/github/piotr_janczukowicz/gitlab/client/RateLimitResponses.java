package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_LIMIT;
import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_NAME;
import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_REMAINING;
import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_RESET;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.DATE;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.RETRY_AFTER;
import static io.github.piotr_janczukowicz.test.http.HttpResponses.response;

import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.HttpStatus;
import io.github.piotr_janczukowicz.util.DateTimeUtils;
import java.time.Instant;

public final class RateLimitResponses {

    public static final String THROTTLE_NAME = "throttle_authenticated_api";

    private RateLimitResponses() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static HttpResponse ok() {
        return response(HttpStatus.OK.code(), null);
    }

    public static HttpResponse status(final HttpStatus status) {
        return response(status.code(), null);
    }

    public static HttpResponse throttled(final Instant date, final Instant reset) {
        return response(
                HttpStatus.TOO_MANY_REQUESTS.code(),
                null,
                DATE,
                DateTimeUtils.toRfc1123(date),
                RATE_LIMIT_LIMIT,
                "2000",
                RATE_LIMIT_REMAINING,
                "0",
                RATE_LIMIT_RESET,
                epoch(reset),
                RATE_LIMIT_NAME,
                THROTTLE_NAME);
    }

    public static HttpResponse throttledAfter(final long seconds) {
        return response(HttpStatus.TOO_MANY_REQUESTS.code(), null, RETRY_AFTER, Long.toString(seconds));
    }

    public static HttpResponse spent(final HttpStatus status, final Instant date, final Instant reset) {
        return response(
                status.code(),
                null,
                DATE,
                DateTimeUtils.toRfc1123(date),
                RATE_LIMIT_LIMIT,
                "2000",
                RATE_LIMIT_REMAINING,
                "0",
                RATE_LIMIT_RESET,
                epoch(reset),
                RATE_LIMIT_NAME,
                THROTTLE_NAME);
    }

    public static String epoch(final Instant instant) {
        return Long.toString(instant.getEpochSecond());
    }
}
