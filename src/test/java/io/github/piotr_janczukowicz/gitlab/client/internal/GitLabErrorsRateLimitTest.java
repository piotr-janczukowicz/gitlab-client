package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_LIMIT;
import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_NAME;
import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_REMAINING;
import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_RESET;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.RETRY_AFTER;
import static io.github.piotr_janczukowicz.test.http.HttpResponses.response;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabApiException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabRateLimitException;
import io.github.piotr_janczukowicz.http.HttpHeaderNames;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.HttpMethod;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.transport.RateLimitGateHeaders;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

@UnitTest
@Isolated
class GitLabErrorsRateLimitTest {

    private static final URI REQUEST_URI = URI.create("https://gitlab.com/api/v4/user");
    private static final Instant DATE = Instant.parse("2026-10-09T12:00:00Z");
    private static final String BODY = "{\"message\":\"Retry later\"}";

    @Test
    void toException_shouldCarryTheQuotaSnapshot_whenQuotaHeadersAreUsable() {
        final GitLabRateLimitException exception = rateLimit(
                429,
                BODY,
                DATE,
                RATE_LIMIT_LIMIT,
                "60",
                RATE_LIMIT_REMAINING,
                "0",
                RATE_LIMIT_RESET,
                Long.toString(DATE.plusSeconds(600).getEpochSecond()),
                RATE_LIMIT_NAME,
                "throttle_authenticated_api");

        assertThat(exception.rateLimit())
                .hasValueSatisfying(snapshot -> assertSoftly(softly -> {
                    softly.assertThat(snapshot.name()).isEqualTo("throttle_authenticated_api");
                    softly.assertThat(snapshot.limit()).isEqualTo(60);
                    softly.assertThat(snapshot.isExhausted()).isTrue();
                }));
    }

    @Test
    void toException_shouldRetryAtTheReset_whenQuotaIsSpentAndNoRetryAfterIsGiven() {
        final GitLabRateLimitException exception = rateLimit(
                429,
                BODY,
                DATE,
                RATE_LIMIT_LIMIT,
                "60",
                RATE_LIMIT_REMAINING,
                "0",
                RATE_LIMIT_RESET,
                Long.toString(DATE.plusSeconds(120).getEpochSecond()),
                RATE_LIMIT_NAME,
                "throttle_authenticated_web");

        assertSoftly(softly -> {
            softly.assertThat(exception.limitName()).contains("throttle_authenticated_web");
            softly.assertThat(exception.retryAt()).contains(DATE.plusSeconds(120));
            softly.assertThat(exception.getMessage()).startsWith("Retry later");
        });
    }

    @Test
    void toException_shouldRetryAtTheReset_whenTheResetIsLaterThanRetryAfter() {
        final GitLabRateLimitException exception = rateLimit(
                429,
                BODY,
                DATE,
                RETRY_AFTER,
                "5",
                RATE_LIMIT_REMAINING,
                "0",
                RATE_LIMIT_RESET,
                Long.toString(DATE.plusSeconds(60).getEpochSecond()),
                RATE_LIMIT_NAME,
                "throttle_authenticated_api");

        assertThat(exception.retryAt()).contains(DATE.plusSeconds(60));
    }

    @Test
    void toException_shouldRetryAfterTheGivenSeconds_whenRetryAfterIsLaterThanTheReset() {
        final GitLabRateLimitException exception = rateLimit(
                429,
                BODY,
                DATE,
                RETRY_AFTER,
                "90",
                RATE_LIMIT_REMAINING,
                "0",
                RATE_LIMIT_RESET,
                Long.toString(DATE.plusSeconds(30).getEpochSecond()),
                RATE_LIMIT_NAME,
                "throttle_authenticated_api");

        assertThat(exception.retryAt()).contains(DATE.plusSeconds(90));
    }

    @Test
    void toException_shouldRetryAfterTheGivenSeconds_whenRetryAfterIsGiven() {
        final GitLabRateLimitException exception = rateLimit(429, null, DATE, RETRY_AFTER, "45");

        assertSoftly(softly -> {
            softly.assertThat(exception.retryAt()).contains(DATE.plusSeconds(45));
            softly.assertThat(exception.limitName()).isEmpty();
        });
    }

    @Test
    void toException_shouldKeepTheThrottleName_whenA429NamesItButHasNoReset() {
        final GitLabRateLimitException exception =
                rateLimit(429, BODY, DATE, RATE_LIMIT_NAME, "throttle_authenticated_api");

        assertSoftly(softly -> {
            softly.assertThat(exception.limitName()).contains("throttle_authenticated_api");
            softly.assertThat(exception.rateLimit()).isEmpty();
        });
    }

    @Test
    void toException_shouldKeepTheThrottleName_whenItIsLiterallyUnknown() {
        final GitLabRateLimitException exception = rateLimit(429, BODY, DATE, RATE_LIMIT_NAME, "unknown");

        assertThat(exception.limitName()).contains("unknown");
    }

    @Test
    void toException_shouldMoveTheResetToTheLocalClock_whenTheServerDateDiffers() {
        final Instant serverNow = DATE.minusSeconds(100);
        final GitLabRateLimitException exception = rateLimit(
                429,
                BODY,
                DATE,
                "Date",
                DateTimeFormatter.RFC_1123_DATE_TIME.format(serverNow.atOffset(ZoneOffset.UTC)),
                RATE_LIMIT_LIMIT,
                "60",
                RATE_LIMIT_REMAINING,
                "0",
                RATE_LIMIT_RESET,
                Long.toString(serverNow.plusSeconds(30).getEpochSecond()));

        assertThat(exception.retryAt()).contains(DATE.plusSeconds(30));
    }

    @Test
    void toException_shouldLeaveRetryAtEmpty_whenTheQuotaIsNotSpentAndNoRetryAfterIsGiven() {
        final GitLabRateLimitException exception = rateLimit(
                429,
                BODY,
                DATE,
                RATE_LIMIT_LIMIT,
                "60",
                RATE_LIMIT_REMAINING,
                "12",
                RATE_LIMIT_RESET,
                Long.toString(DATE.plusSeconds(120).getEpochSecond()));

        assertThat(exception.retryAt()).isEmpty();
    }

    @Test
    void toException_shouldNameTheThrottleAndTheWait_whenBothAreKnown() {
        final GitLabRateLimitException exception = rateLimit(
                429,
                BODY,
                DATE,
                RATE_LIMIT_NAME,
                "throttle_authenticated_api",
                RATE_LIMIT_LIMIT,
                "60",
                RATE_LIMIT_REMAINING,
                "0",
                RATE_LIMIT_RESET,
                Long.toString(DATE.plusSeconds(120).getEpochSecond()));

        assertThat(exception.getMessage())
                .isEqualTo(
                        "Retry later [rate limit throttle_authenticated_api; retry at 2026-10-09T12:02:00Z, in 120 s]");
    }

    @Test
    void toException_shouldAddNoSuffix_whenNeitherThrottleNorWaitIsKnown() {
        final GitLabRateLimitException exception = rateLimit(429, BODY, DATE);

        assertThat(exception.getMessage()).isEqualTo("Retry later");
    }

    @Test
    void isBlockedLocally_shouldSurviveSerialization_whenTheGateReplayedTheLimit() throws Exception {
        final GitLabRateLimitException exception =
                rateLimit(429, BODY, DATE, HttpHeaderNames.X_CLIENT_RATE_LIMIT_GATE, RateLimitGateHeaders.BLOCKED);

        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(exception);
        }
        final GitLabRateLimitException copy;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            copy = (GitLabRateLimitException) in.readObject();
        }

        assertSoftly(softly -> {
            softly.assertThat(exception.isBlockedLocally()).isTrue();
            softly.assertThat(copy.isBlockedLocally()).isTrue();
        });
    }

    @Test
    void toException_shouldStillCapTheMessage_whenGitLabMessageIsHuge() {
        final String body = "{\"message\":\"throttled " + "x".repeat(3000) + "\"}";

        final GitLabRateLimitException exception = rateLimit(429, body, DATE);

        assertThat(exception.getMessage()).endsWith("[truncated]").hasSizeLessThan(1100);
    }

    @Test
    void accessors_shouldBeEmpty_whenExceptionHasNoRateLimitInfo() {
        final GitLabRateLimitException exception = new GitLabRateLimitException(
                "rate",
                new GitLabRateLimitException.ResponseDetails(429, null, HttpHeaders.empty(), null, null),
                null,
                null,
                null);

        assertSoftly(softly -> {
            softly.assertThat(exception.rateLimit()).isEmpty();
            softly.assertThat(exception.retryAt()).isEmpty();
            softly.assertThat(exception.limitName()).isEmpty();
            softly.assertThat(exception.getMessage()).isEqualTo("rate");
        });
    }

    @Test
    void toException_shouldReadSystemClock_whenSystemClockIsGiven() {
        final HttpResponse response = new HttpResponse(429, HttpHeaders.of(RETRY_AFTER, "45"), null);

        final GitLabApiException exception =
                GitLabErrors.toException(HttpMethod.GET, response, REQUEST_URI, Clock.systemUTC());

        assertThat(((GitLabRateLimitException) exception).retryAt().orElseThrow())
                .isAfter(Instant.now().plusSeconds(30));
    }

    private static GitLabRateLimitException rateLimit(
            final int status, final String body, final Instant now, final String... namesAndValues) {
        final HttpResponse response = response(status, body, namesAndValues);
        return (GitLabRateLimitException)
                GitLabErrors.toException(HttpMethod.GET, response, REQUEST_URI, Clock.fixed(now, ZoneOffset.UTC));
    }
}
