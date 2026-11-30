package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_LIMIT;
import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_NAME;
import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_REMAINING;
import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_RESET;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.RETRY_AFTER;
import static io.github.piotr_janczukowicz.test.TestClients.GITLAB_BASE;
import static io.github.piotr_janczukowicz.test.http.HttpResponses.response;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.piotr_janczukowicz.gitlab.client.GitLabClient;
import io.github.piotr_janczukowicz.gitlab.client.RateLimitResponses;
import io.github.piotr_janczukowicz.gitlab.client.TestGitLabClients;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabForbiddenException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabRateLimitException;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitSnapshot;
import io.github.piotr_janczukowicz.http.HttpBody;
import io.github.piotr_janczukowicz.http.HttpMethod;
import io.github.piotr_janczukowicz.http.HttpRequest;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.HttpStatus;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.internal.RetryingTransports;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import io.github.piotr_janczukowicz.http.transport.RateLimitEvent;
import io.github.piotr_janczukowicz.http.transport.RetryConfiguration;
import io.github.piotr_janczukowicz.http.transport.RetryingHttpTransport;
import io.github.piotr_janczukowicz.test.TestClients;
import io.github.piotr_janczukowicz.test.http.HttpTransportMocks;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import nl.altindag.log.LogCaptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

@UnitTest
@Isolated
class GitLabClientRateLimitRetryTest {

    private static final int FORBIDDEN = HttpStatus.FORBIDDEN.code();
    private static final int TOO_MANY = HttpStatus.TOO_MANY_REQUESTS.code();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-14T12:00:00Z"), ZoneOffset.UTC);
    private static final HttpCall GET_USER = HttpCall.get("/user");

    private final Deque<AutoCloseable> opened = new ArrayDeque<>();
    private HttpTransport delegate;

    @AfterEach
    void closeClients() throws Exception {
        while (!opened.isEmpty()) {
            opened.pop().close();
        }
    }

    @BeforeEach
    void setUpDelegate() {
        delegate = HttpTransportMocks.mock();
    }

    @Test
    void execute_shouldRetryTooManyRequests_whenClientWrapsInjectedTransport() throws Exception {
        when(delegate.execute(any())).thenReturn(RateLimitResponses.throttledAfter(1), RateLimitResponses.ok());

        final HttpResponse response = clientWithRetry(withoutWaits().build()).execute(GET_USER);

        assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.code());
        verify(delegate, times(2)).execute(any());
    }

    @Test
    void execute_shouldRetry_whenTooManyRequestsWithZeroRemainingAndPastReset() throws Exception {
        final HttpResponse limited = response(TOO_MANY, null, RATE_LIMIT_REMAINING, "0", RATE_LIMIT_RESET, "0");
        when(delegate.execute(any())).thenReturn(limited, RateLimitResponses.ok());
        final RetryConfiguration retry = RetryConfiguration.builder()
                .rateLimitJitter(Duration.ZERO)
                .clockSkewMargin(Duration.ZERO)
                .minRateLimitWait(Duration.ZERO)
                .build();

        final HttpResponse response = clientWithRetry(retry).execute(GET_USER);

        assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.code());
        verify(delegate, times(2)).execute(any());
    }

    @Test
    void execute_shouldThrowRateLimit_whenResetExceedsMaxWait() throws Exception {
        final Instant resetAt = CLOCK.instant().plus(Duration.ofMinutes(40)).truncatedTo(ChronoUnit.SECONDS);
        when(delegate.execute(any()))
                .thenReturn(response(
                        TOO_MANY,
                        null,
                        RATE_LIMIT_LIMIT,
                        "2000",
                        RATE_LIMIT_REMAINING,
                        "0",
                        RATE_LIMIT_RESET,
                        RateLimitResponses.epoch(resetAt)));
        final List<Duration> sleeps = new ArrayList<>();
        final GitLabClient client = clientOnClock(detectingRetry(Duration.ofSeconds(5)), CLOCK, sleeps);

        final Throwable thrown = catchThrowable(() -> client.execute(GET_USER));

        assertThat(thrown)
                .isInstanceOf(GitLabRateLimitException.class)
                .extracting(ex -> ((GitLabRateLimitException) ex).retryAt().orElseThrow())
                .isEqualTo(resetAt);
        verify(delegate, times(1)).execute(any());
    }

    @Test
    void execute_shouldThrowRateLimitWithoutWaiting_whenResetIsFortyMinutesAwayUnderDefaults() throws Exception {
        final Instant resetAt = CLOCK.instant().plus(Duration.ofMinutes(40)).truncatedTo(ChronoUnit.SECONDS);
        when(delegate.execute(any())).thenReturn(RateLimitResponses.throttled(CLOCK.instant(), resetAt));
        final RetryConfiguration retry =
                RetryConfiguration.builder().rateLimitJitter(Duration.ZERO).build();
        final List<Duration> sleeps = new ArrayList<>();
        final GitLabClient client = clientOnClock(retry, CLOCK, sleeps);

        final Throwable thrown = catchThrowable(() -> client.execute(GET_USER));

        assertSoftly(softly -> {
            softly.assertThat(thrown).isInstanceOf(GitLabRateLimitException.class);
            softly.assertThat(sleeps).isEmpty();
        });
        verify(delegate, times(1)).execute(any());
    }

    @Test
    void lastRateLimit_shouldStampWithInjectedClock_whenClientHasClock() throws Exception {
        when(delegate.execute(any()))
                .thenReturn(response(
                        HttpStatus.OK.code(),
                        null,
                        RATE_LIMIT_LIMIT,
                        "2000",
                        RATE_LIMIT_REMAINING,
                        "1990",
                        RATE_LIMIT_RESET,
                        "1767225600",
                        RATE_LIMIT_NAME,
                        RateLimitResponses.THROTTLE_NAME));

        final GitLabRateLimitSnapshot snapshot;
        try (final GitLabClient client = DefaultGitLabClient.builder(
                        delegate, TestClients.configuration(GITLAB_BASE), TestClients.auth())
                .userAgent(TestClients.USER_AGENT)
                .clock(CLOCK)
                .build()) {
            client.execute(HttpCall.get("/user"));
            snapshot = client.lastRateLimit().orElseThrow();
        }

        assertThat(snapshot.observedAt()).isEqualTo(CLOCK.instant());
    }

    @Test
    void execute_shouldRetryUntilBudgetIsUsed_whenLimitHasNoReset() throws Exception {
        when(delegate.execute(any())).thenReturn(response(TOO_MANY, null, RATE_LIMIT_REMAINING, "0"));
        final GitLabClient client = clientWithRetry(detectingRetry(Duration.ZERO));

        final Throwable thrown = catchThrowable(() -> client.execute(GET_USER));

        assertThat(thrown).isInstanceOf(GitLabRateLimitException.class);
        verify(delegate, times(4)).execute(any());
    }

    @Test
    void execute_shouldThrowAuthorization_whenOrdinaryForbidden() throws Exception {
        when(delegate.execute(any())).thenReturn(RateLimitResponses.status(HttpStatus.FORBIDDEN));
        final GitLabClient client = clientWithRetry(detectingRetry(Duration.ofSeconds(5)));

        final Throwable thrown = catchThrowable(() -> client.execute(GET_USER));

        assertThat(thrown).isInstanceOf(GitLabForbiddenException.class);
        verify(delegate, times(1)).execute(any());
    }

    @Test
    void execute_shouldThrowForbidden_whenRetryAfterComesWithoutRateLimitHeaders() throws Exception {
        when(delegate.execute(any())).thenReturn(response(FORBIDDEN, null, RETRY_AFTER, "30"));
        final GitLabClient client = clientWithRetry(detectingRetry(Duration.ofSeconds(5)));

        final Throwable thrown = catchThrowable(() -> client.execute(GET_USER));

        assertThat(thrown).isInstanceOf(GitLabForbiddenException.class);
        verify(delegate, times(1)).execute(any());
    }

    @Test
    void execute_shouldApplyGitLabDetector_whenConfiguredRetryHasNoDetector() throws Exception {
        final HttpResponse limited = RateLimitResponses.throttledAfter(1);
        when(delegate.execute(any())).thenReturn(limited, limited, RateLimitResponses.ok());
        final RetryConfiguration retry = withoutWaits().maxRateLimitAttempts(3).build();

        final HttpResponse response = configuredClient(retry).execute(GET_USER);

        assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.code());
        verify(delegate, times(3)).execute(any());
    }

    @Test
    void execute_shouldHonorConfiguredAttempts_whenRetrySet() throws Exception {
        when(delegate.execute(any())).thenReturn(RateLimitResponses.throttledAfter(1));
        final RetryConfiguration retry = withoutWaits().maxRateLimitAttempts(1).build();
        final GitLabClient client = configuredClient(retry);

        final Throwable thrown = catchThrowable(() -> client.execute(GET_USER));

        assertThat(thrown).isInstanceOf(GitLabRateLimitException.class);
        verify(delegate, times(1)).execute(any());
    }

    @Test
    void execute_shouldNotThrowUnchecked_whenResetHeaderIsOutOfRange() throws Exception {
        final HttpResponse limited =
                response(TOO_MANY, null, RATE_LIMIT_REMAINING, "0", RATE_LIMIT_RESET, "9223372036854775807");
        when(delegate.execute(any())).thenReturn(limited);
        final RetryConfiguration retry = RetryConfiguration.builder()
                .minRateLimitWait(Duration.ZERO)
                .maxRateLimitWait(Duration.ofSeconds(1))
                .rateLimitJitter(Duration.ZERO)
                .build();
        final GitLabClient client = configuredClient(retry);

        final Throwable thrown = catchThrowable(() -> client.execute(GET_USER));

        assertThat(thrown).isInstanceOf(GitLabRateLimitException.class);
    }

    @Test
    void execute_shouldWaitUntilReset_whenTooManyRequestsWithZeroRemaining() throws Exception {
        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final Instant reset = stack.start().plusSeconds(120);
            when(delegate.execute(any()))
                    .thenReturn(RateLimitResponses.throttled(stack.start(), reset), RateLimitResponses.ok());

            final HttpResponse response = stack.client().execute(GET_USER);

            assertSoftly(softly -> {
                softly.assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(stack.sleeps()).containsExactly(Duration.ofSeconds(121));
            });
        }
    }

    @Test
    void execute_shouldWaitRetryAfter_whenTooManyRequestsHasNoQuotaHeaders() throws Exception {
        when(delegate.execute(any())).thenReturn(RateLimitResponses.throttledAfter(30), RateLimitResponses.ok());

        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final HttpResponse response = stack.client().execute(GET_USER);

            assertSoftly(softly -> {
                softly.assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(stack.sleeps()).containsExactly(Duration.ofSeconds(30));
            });
        }
    }

    @Test
    void execute_shouldWaitSixtySeconds_whenTooManyRequestsNamesNoWait() throws Exception {
        when(delegate.execute(any())).thenReturn(response(TOO_MANY, null), RateLimitResponses.ok());

        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final HttpResponse response = stack.client().execute(GET_USER);

            assertSoftly(softly -> {
                softly.assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(stack.sleeps()).containsExactly(Duration.ofSeconds(60));
            });
        }
    }

    @Test
    void execute_shouldWaitSixtySeconds_whenRetryAfterIsNotPositive() throws Exception {
        when(delegate.execute(any())).thenReturn(response(TOO_MANY, null, RETRY_AFTER, "0"), RateLimitResponses.ok());

        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final HttpResponse response = stack.client().execute(GET_USER);

            assertSoftly(softly -> {
                softly.assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(stack.sleeps()).containsExactly(Duration.ofSeconds(60));
            });
        }
    }

    @Test
    void execute_shouldDoubleWait_whenLimitRepeats() throws Exception {
        final HttpResponse limited = response(TOO_MANY, null);
        when(delegate.execute(any())).thenReturn(limited, limited, limited, RateLimitResponses.ok());

        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final HttpResponse response = stack.client().execute(GET_USER);

            assertSoftly(softly -> {
                softly.assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(stack.sleeps())
                        .containsExactly(Duration.ofSeconds(60), Duration.ofSeconds(120), Duration.ofSeconds(240));
            });
        }
    }

    @Test
    void execute_shouldThrowWithDetails_whenEveryAttemptIsLimited() throws Exception {
        final HttpResponse limited =
                response(TOO_MANY, "{\"message\":\"Retry later\"}", RATE_LIMIT_NAME, "throttle_unauthenticated_api");
        when(delegate.execute(any())).thenReturn(limited);

        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final GitLabClient client = stack.client();

            final Throwable thrown = catchThrowable(() -> client.execute(GET_USER));

            assertThat(thrown).isInstanceOf(GitLabRateLimitException.class);
            final GitLabRateLimitException exception = (GitLabRateLimitException) thrown;
            assertSoftly(softly -> {
                softly.assertThat(exception.statusCode()).isEqualTo(TOO_MANY);
                softly.assertThat(exception.getMessage()).startsWith("Retry later");
                softly.assertThat(stack.sleeps()).hasSize(3);
            });
        }
        verify(delegate, times(4)).execute(any());
    }

    @ParameterizedTest
    @CsvSource({"POST,201", "PATCH,200", "DELETE,204"})
    void execute_shouldResendBody_whenWriteIsLimited(final HttpMethod method, final int successStatus)
            throws Exception {
        final byte[] payload = {1, 2, 3};
        when(delegate.execute(any())).thenReturn(RateLimitResponses.throttledAfter(60), response(successStatus, null));
        final ArgumentCaptor<HttpRequest> sent = ArgumentCaptor.forClass(HttpRequest.class);

        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final HttpResponse response = stack.client()
                    .execute(HttpCall.of(method, "/projects/1/issues").withBody(HttpBody.of(payload)));

            assertSoftly(softly -> {
                softly.assertThat(response.statusCode()).isEqualTo(successStatus);
                softly.assertThat(stack.sleeps()).containsExactly(Duration.ofSeconds(60));
            });
        }

        verify(delegate, times(2)).execute(sent.capture());
        assertThat(sent.getAllValues())
                .extracting(request -> request.mapBody(bytes -> bytes, () -> new byte[0]))
                .containsExactly(payload, payload);
    }

    @Test
    void execute_shouldRetryHead_whenTooManyRequestsHasRetryAfter() throws Exception {
        when(delegate.execute(any())).thenReturn(RateLimitResponses.throttledAfter(5), RateLimitResponses.ok());

        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final HttpResponse response = stack.client().execute(HttpCall.of(HttpMethod.HEAD, "/projects/1"));

            assertSoftly(softly -> {
                softly.assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(stack.sleeps()).containsExactly(Duration.ofSeconds(5));
            });
        }
    }

    @Test
    void execute_shouldReportGiveUp_whenResetIsBeyondTheCap() throws Exception {
        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final Instant reset = stack.start().plus(Duration.ofMinutes(40));
            when(delegate.execute(any())).thenReturn(RateLimitResponses.throttled(stack.start(), reset));
            final GitLabClient client = stack.client();

            final Throwable thrown;
            try (final LogCaptor logs = LogCaptor.forClass(RetryingHttpTransport.class)) {
                thrown = catchThrowable(() -> client.execute(GET_USER));
                assertThat(logs.getInfoLogs())
                        .singleElement()
                        .asString()
                        .contains("not retrying after rate-limit attempt 1")
                        .contains("asks for a wait of 2401000 ms, more than the 300000 ms allowed");
            }

            assertThat(thrown).isInstanceOf(GitLabRateLimitException.class);
            assertThat(stack.events())
                    .singleElement()
                    .satisfies(event -> assertSoftly(softly -> {
                        softly.assertThat(event.type()).isEqualTo(RateLimitEvent.Type.GIVE_UP_WAIT_TOO_LONG);
                        softly.assertThat(event.delay())
                                .isEqualTo(Duration.ofMinutes(40).plusSeconds(1));
                        softly.assertThat(event.statusCode()).isEqualTo(TOO_MANY);
                    }));
        }
        verify(delegate, times(1)).execute(any());
    }

    private static RetryConfiguration.Builder withoutWaits() {
        return RetryConfiguration.builder().minRateLimitWait(Duration.ZERO).rateLimitJitter(Duration.ZERO);
    }

    private GitLabClient configuredClient(final RetryConfiguration retry) {
        final RetryingHttpTransport retrying =
                new RetryingHttpTransport(delegate, retry, GitLabRateLimitDetector.INSTANCE);
        final GitLabClient client =
                TestGitLabClients.raw(retrying, TestClients.configuration(GITLAB_BASE), TestClients.auth());
        opened.push(retrying);
        opened.push(client);
        return client;
    }

    private static RetryConfiguration detectingRetry(final Duration maxRateLimitWait) {
        return RetryConfiguration.builder()
                .minRateLimitWait(Duration.ZERO)
                .maxRateLimitWait(maxRateLimitWait)
                .rateLimitJitter(Duration.ZERO)
                .build();
    }

    private GitLabClient clientWithRetry(final RetryConfiguration retry) {
        return configuredClient(retry);
    }

    private GitLabClient clientOnClock(final RetryConfiguration retry, final Clock clock, final List<Duration> sleeps) {
        final RetryingHttpTransport retrying =
                RetryingTransports.create(delegate, retry, GitLabRateLimitDetector.INSTANCE, sleeps::add, clock);
        final GitLabClient client = DefaultGitLabClient.builder(
                        retrying, TestClients.configuration(GITLAB_BASE), TestClients.auth())
                .userAgent(TestClients.USER_AGENT)
                .clock(clock)
                .build();
        opened.push(retrying);
        opened.push(client);
        return client;
    }
}
