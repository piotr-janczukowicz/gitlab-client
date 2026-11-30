package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_REMAINING;
import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.RATE_LIMIT_RESET;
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
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabRateLimitException;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitSnapshot;
import io.github.piotr_janczukowicz.http.HttpHeaderNames;
import io.github.piotr_janczukowicz.http.HttpMethod;
import io.github.piotr_janczukowicz.http.HttpRequest;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.HttpStatus;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import io.github.piotr_janczukowicz.http.transport.RateLimitEvent;
import io.github.piotr_janczukowicz.http.transport.RateLimitGateHeaders;
import io.github.piotr_janczukowicz.test.TestClients;
import io.github.piotr_janczukowicz.test.http.HttpTransportMocks;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@UnitTest
@Isolated
class GitLabClientRateLimitGateTest {

    private static final HttpCall GET_USER = HttpCall.get("/user");
    private static final HttpCall CREATE_PROJECT = HttpCall.of(HttpMethod.POST, "/projects");

    private HttpTransport delegate;

    @BeforeEach
    void setUpDelegate() {
        delegate = HttpTransportMocks.mock();
    }

    @Test
    void execute_shouldWaitForApplicationLimit_whenAnotherCallOfTheSamePathWasRejected() throws Exception {
        final AtomicReference<RateLimitStack> stackRef = new AtomicReference<>();
        final List<Integer> sleepsSeenByDelegate = new ArrayList<>();
        final Deque<HttpResponse> responses =
                new ArrayDeque<>(List.of(throttledAfter60(), throttledAfter60(), RateLimitResponses.ok()));
        when(delegate.execute(any())).thenAnswer(invocation -> {
            sleepsSeenByDelegate.add(stackRef.get().sleeps().size());
            return responses.poll();
        });

        try (final RateLimitStack stack = new RateLimitStack(delegate, builder -> builder.maxRateLimitAttempts(2))) {
            final GitLabClient client = stack.client();
            stackRef.set(stack);

            final Throwable first = catchThrowable(() -> client.execute(GET_USER));
            final HttpResponse second = get(stack);

            assertSoftly(softly -> {
                softly.assertThat(first).isInstanceOf(GitLabRateLimitException.class);
                softly.assertThat(second.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(stack.sleeps()).containsExactly(Duration.ofSeconds(60), Duration.ofSeconds(60));
                softly.assertThat(sleepsSeenByDelegate).containsExactly(0, 1, 2);
            });
        }
    }

    @Test
    void execute_shouldKeepApplicationLimitApartFromOtherPaths_whenOnePathIsLimitedForLong() throws Exception {
        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final GitLabClient client = stack.client();
            when(delegate.execute(any()))
                    .thenReturn(RateLimitResponses.throttledAfter(86_400), RateLimitResponses.ok());

            final Throwable creation = catchThrowable(() -> client.execute(CREATE_PROJECT));
            final HttpResponse read = client.execute(HttpCall.get("/projects/1"));
            final Throwable creationAgain = catchThrowable(() -> client.execute(CREATE_PROJECT));

            final GitLabRateLimitException blocked = (GitLabRateLimitException) creationAgain;
            assertSoftly(softly -> {
                softly.assertThat(creation).isInstanceOf(GitLabRateLimitException.class);
                softly.assertThat(read.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(blocked.headers().get(HttpHeaderNames.X_CLIENT_RATE_LIMIT_GATE))
                        .contains(RateLimitGateHeaders.BLOCKED);
                softly.assertThat(stack.sleeps()).isEmpty();
                softly.assertThat(stack.events())
                        .extracting(RateLimitEvent::type)
                        .containsExactly(RateLimitEvent.Type.GIVE_UP_WAIT_TOO_LONG, RateLimitEvent.Type.GATE_FAIL_FAST);
                softly.assertThat(stack.events().get(1).bucket()).isEqualTo("POST /api/v4/projects");
            });
            verify(delegate, times(2)).execute(any());
        }
    }

    @Test
    void execute_shouldReportQuotaOnce_whenSecondCallIsRefusedByTheGate() throws Exception {
        final List<GitLabRateLimitSnapshot> snapshots = new ArrayList<>();
        try (final RateLimitStack stack = RateLimitStack.listening(delegate, snapshots::add)) {
            final GitLabClient client = stack.client();
            final Instant reset = stack.start().plus(Duration.ofMinutes(30));
            when(delegate.execute(any())).thenReturn(RateLimitResponses.throttled(stack.start(), reset));

            final Throwable rejected = catchThrowable(() -> client.execute(GET_USER));
            final Throwable replayed = catchThrowable(() -> client.execute(GET_USER));

            assertSoftly(softly -> {
                softly.assertThat(rejected).isInstanceOf(GitLabRateLimitException.class);
                softly.assertThat(((GitLabRateLimitException) rejected).isBlockedLocally())
                        .isFalse();
                softly.assertThat(replayed).isInstanceOf(GitLabRateLimitException.class);
                softly.assertThat(((GitLabRateLimitException) replayed).isBlockedLocally())
                        .isTrue();
                softly.assertThat(snapshots).singleElement().satisfies(snapshot -> {
                    assertThat(snapshot.name()).isEqualTo(RateLimitResponses.THROTTLE_NAME);
                    assertThat(snapshot.remaining()).isZero();
                });
            });
            verify(delegate, times(1)).execute(any());
        }
    }

    @Test
    void execute_shouldNotHoldBackOtherCredential_whenTheLimitHitsOne() throws Exception {
        when(delegate.execute(any()))
                .thenReturn(
                        RateLimitResponses.throttled(
                                Instant.now(), Instant.now().plusSeconds(1800)),
                        RateLimitResponses.ok());

        try (final RateLimitStack stack = new RateLimitStack(delegate, builder -> builder.maxRateLimitAttempts(1))) {
            final GitLabClient client = stack.client();
            final Throwable first = catchThrowable(() -> client.execute(GET_USER));
            stack.use(AuthenticationProviders.bearer("another-token"));

            final HttpResponse other = stack.client().execute(HttpCall.get("/user"));

            assertSoftly(softly -> {
                softly.assertThat(first).isInstanceOf(GitLabRateLimitException.class);
                softly.assertThat(other.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(stack.sleeps()).isEmpty();
            });
        }
    }

    @Test
    void execute_shouldNotHoldBackAnonymousCall_whenTokenCallWasLimited() throws Exception {
        when(delegate.execute(any()))
                .thenReturn(
                        RateLimitResponses.throttled(
                                Instant.now(), Instant.now().plusSeconds(1800)),
                        RateLimitResponses.ok());

        try (final RateLimitStack stack = new RateLimitStack(delegate, builder -> builder.maxRateLimitAttempts(1))) {
            final GitLabClient client = stack.client();
            final Throwable limited = catchThrowable(() -> client.execute(GET_USER));
            stack.use(AuthenticationProviders.none());

            final HttpResponse anonymous = stack.client().execute(HttpCall.get("/user"));

            assertSoftly(softly -> {
                softly.assertThat(limited).isInstanceOf(GitLabRateLimitException.class);
                softly.assertThat(anonymous.statusCode()).isEqualTo(HttpStatus.OK.code());
            });
        }
    }

    @Test
    void execute_shouldNotHoldBackTokenCall_whenAnonymousCallWasLimited() throws Exception {
        when(delegate.execute(any()))
                .thenReturn(
                        RateLimitResponses.throttled(
                                Instant.now(), Instant.now().plusSeconds(1800)),
                        RateLimitResponses.ok());

        try (final RateLimitStack stack = new RateLimitStack(delegate, builder -> builder.maxRateLimitAttempts(1))) {
            final GitLabClient client = stack.client();
            stack.use(AuthenticationProviders.none());
            final Throwable limited = catchThrowable(() -> client.execute(GET_USER));
            stack.use(TestClients.auth());

            final HttpResponse token = get(stack);

            assertSoftly(softly -> {
                softly.assertThat(limited).isInstanceOf(GitLabRateLimitException.class);
                softly.assertThat(token.statusCode()).isEqualTo(HttpStatus.OK.code());
            });
        }
    }

    @Test
    void execute_shouldFailFastWithoutSending_whenBlockOutlastsMaxRateLimitWait() throws Exception {
        when(delegate.execute(any())).thenReturn(RateLimitResponses.throttledAfter(3600));

        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final GitLabClient client = stack.client();
            final Throwable first = catchThrowable(() -> client.execute(GET_USER));

            final Throwable second = catchThrowable(() -> client.execute(GET_USER));

            final GitLabRateLimitException blocked = (GitLabRateLimitException) second;
            assertSoftly(softly -> {
                softly.assertThat(first).isInstanceOf(GitLabRateLimitException.class);
                softly.assertThat(blocked.headers().get(HttpHeaderNames.X_CLIENT_RATE_LIMIT_GATE))
                        .contains(RateLimitGateHeaders.BLOCKED);
                softly.assertThat(blocked.isBlockedLocally()).isTrue();
            });
        }
        verify(delegate, times(1)).execute(any());
    }

    @Test
    void execute_shouldFailFastWithoutSending_whenBlockOutlastsTotalDeadline() throws Exception {
        when(delegate.execute(any())).thenReturn(RateLimitResponses.throttledAfter(60));

        try (final RateLimitStack stack = new RateLimitStack(
                delegate, builder -> builder.maxRateLimitAttempts(1).totalDeadline(Duration.ofSeconds(10)))) {
            final GitLabClient client = stack.client();
            catchThrowable(() -> client.execute(GET_USER));

            final Throwable second = catchThrowable(() -> client.execute(GET_USER));

            assertThat(((GitLabRateLimitException) second).headers().get(HttpHeaderNames.X_CLIENT_RATE_LIMIT_GATE))
                    .contains(RateLimitGateHeaders.BLOCKED);
        }
        verify(delegate, times(1)).execute(any());
    }

    @Test
    void execute_shouldSendImmediately_whenCoordinationIsOff() throws Exception {
        when(delegate.execute(any())).thenReturn(RateLimitResponses.throttledAfter(60), RateLimitResponses.ok());

        try (final RateLimitStack stack = new RateLimitStack(
                delegate, builder -> builder.maxRateLimitAttempts(1).coordinateRateLimits(false))) {
            final GitLabClient client = stack.client();
            catchThrowable(() -> client.execute(GET_USER));

            final HttpResponse second = get(stack);

            assertSoftly(softly -> {
                softly.assertThat(second.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(stack.sleeps()).isEmpty();
                softly.assertThat(stack.gateSize()).isZero();
            });
        }
    }

    @Test
    void execute_shouldSpreadWaiters_whenInjectedRandomDrawsDifferentJitter() throws Exception {
        when(delegate.execute(any()))
                .thenReturn(throttledAfter60(), throttledAfter60(), RateLimitResponses.ok(), RateLimitResponses.ok());
        final RandomGenerator random = randomDrawing(Duration.ZERO, Duration.ofSeconds(3), Duration.ofSeconds(8));
        final List<Duration> sleeps = new ArrayList<>();

        try (final RateLimitStack stack = new RateLimitStack(
                delegate,
                builder -> builder.maxRateLimitAttempts(2).rateLimitJitter(Duration.ofSeconds(10)),
                random,
                sleeps::add)) {
            final GitLabClient client = stack.client();
            catchThrowable(() -> client.execute(GET_USER));
            get(stack);
            get(stack);
        }

        assertThat(sleeps)
                .containsExactly(Duration.ofSeconds(60), Duration.ofSeconds(63), Duration.ofSeconds(68))
                .allSatisfy(sleep -> assertThat(sleep)
                        .isGreaterThanOrEqualTo(Duration.ofSeconds(60))
                        .isLessThan(Duration.ofSeconds(70)));
    }

    @Test
    void execute_shouldNotReachDelegate_whenThreadsWaitForABlock() throws Exception {
        final AtomicInteger calls = new AtomicInteger();
        when(delegate.execute(any())).thenAnswer(invocation -> {
            calls.incrementAndGet();
            return calls.get() <= 2 ? throttledAfter60() : RateLimitResponses.ok();
        });
        final CountDownLatch bothWaiting = new CountDownLatch(2);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicReference<RateLimitStack> stackRef = new AtomicReference<>();
        final AtomicBoolean racing = new AtomicBoolean();
        final ExecutorService executor = Executors.newFixedThreadPool(2);

        try (final RateLimitStack stack =
                new RateLimitStack(delegate, builder -> builder.maxRateLimitAttempts(2), null, duration -> {
                    if (racing.get()) {
                        bothWaiting.countDown();
                        release.await(10, TimeUnit.SECONDS);
                    }
                    stackRef.get().clock().advance(duration);
                })) {
            final GitLabClient client = stack.client();
            stackRef.set(stack);
            catchThrowable(() -> client.execute(GET_USER));
            racing.set(true);
            final Future<HttpResponse> a = executor.submit(() -> get(stack));
            final Future<HttpResponse> b = executor.submit(() -> get(stack));

            final boolean waiting = bothWaiting.await(10, TimeUnit.SECONDS);
            final int callsDuringBlock = calls.get();
            release.countDown();
            final int statusA = a.get(10, TimeUnit.SECONDS).statusCode();
            final int statusB = b.get(10, TimeUnit.SECONDS).statusCode();

            assertSoftly(softly -> {
                softly.assertThat(waiting).isTrue();
                softly.assertThat(callsDuringBlock).isEqualTo(2);
                softly.assertThat(statusA).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(statusB).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(calls.get()).isEqualTo(4);
            });
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void execute_shouldWaitForResetWithoutSending_whenSuccessSpentTheQuota() throws Exception {
        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final Instant reset = stack.start().plus(Duration.ofMinutes(2));
            final List<Instant> sentAt = new ArrayList<>();
            when(delegate.execute(any())).thenAnswer(invocation -> {
                sentAt.add(stack.clock().instant());
                return sentAt.size() == 1
                        ? RateLimitResponses.spent(HttpStatus.OK, stack.start(), reset)
                        : RateLimitResponses.ok();
            });

            final HttpResponse first = get(stack);
            final HttpResponse second = get(stack);

            assertSoftly(softly -> {
                softly.assertThat(first.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(second.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(stack.sleeps()).containsExactly(Duration.ofSeconds(121));
                softly.assertThat(sentAt)
                        .containsExactly(stack.start(), stack.start().plusSeconds(121));
            });
        }
    }

    @Test
    void execute_shouldFailFastWithClientSideBlock_whenSuccessSpentTheQuotaUntilALaterReset() throws Exception {
        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final GitLabClient client = stack.client();
            final Instant reset = stack.start().plus(Duration.ofMinutes(10));
            when(delegate.execute(any())).thenReturn(RateLimitResponses.spent(HttpStatus.OK, stack.start(), reset));

            final HttpResponse first = get(stack);
            final Throwable second = catchThrowable(() -> client.execute(GET_USER));

            assertSoftly(softly -> {
                softly.assertThat(first.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(second).isInstanceOf(GitLabRateLimitException.class);
                softly.assertThat(((GitLabRateLimitException) second).isBlockedLocally())
                        .isTrue();
                softly.assertThat(stack.sleeps()).isEmpty();
            });
            verify(delegate, times(1)).execute(any());
        }
    }

    @Test
    void execute_shouldSendNextCall_whenSuccessLeavesQuotaRemaining() throws Exception {
        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final Instant reset = stack.start().plus(Duration.ofMinutes(10));
            when(delegate.execute(any()))
                    .thenReturn(
                            response(
                                    HttpStatus.OK.code(),
                                    null,
                                    RATE_LIMIT_REMAINING,
                                    "1999",
                                    RATE_LIMIT_RESET,
                                    RateLimitResponses.epoch(reset)),
                            RateLimitResponses.ok());
            get(stack);

            final HttpResponse second = get(stack);

            assertSoftly(softly -> {
                softly.assertThat(second.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(stack.sleeps()).isEmpty();
            });
            verify(delegate, times(2)).execute(any());
        }
    }

    @Test
    void execute_shouldSendNextCall_whenSuccessHasNoRemainingHeader() throws Exception {
        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final Instant reset = stack.start().plus(Duration.ofMinutes(10));
            when(delegate.execute(any()))
                    .thenReturn(
                            response(HttpStatus.OK.code(), null, RATE_LIMIT_RESET, RateLimitResponses.epoch(reset)),
                            RateLimitResponses.ok());
            get(stack);

            final HttpResponse second = get(stack);

            assertSoftly(softly -> {
                softly.assertThat(second.statusCode()).isEqualTo(HttpStatus.OK.code());
                softly.assertThat(stack.sleeps()).isEmpty();
            });
            verify(delegate, times(2)).execute(any());
        }
    }

    @Test
    void execute_shouldFailFastWithClientSideBlock_whenNotModifiedSpentTheQuota() throws Exception {
        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final GitLabClient client = stack.client();
            final Instant reset = stack.start().plus(Duration.ofMinutes(10));
            when(delegate.execute(any()))
                    .thenReturn(RateLimitResponses.spent(HttpStatus.NOT_MODIFIED, stack.start(), reset));
            final HttpResponse first = client.execute(HttpCall.get("/user"), Set.of(HttpStatus.NOT_MODIFIED.code()));

            final Throwable second = catchThrowable(() -> client.execute(GET_USER));

            assertSoftly(softly -> {
                softly.assertThat(first.statusCode()).isEqualTo(HttpStatus.NOT_MODIFIED.code());
                softly.assertThat(second).isInstanceOf(GitLabRateLimitException.class);
                softly.assertThat(((GitLabRateLimitException) second).isBlockedLocally())
                        .isTrue();
            });
            verify(delegate, times(1)).execute(any());
        }
    }

    private static RandomGenerator randomDrawing(final Duration... jitters) {
        final Deque<Long> draws = new ArrayDeque<>();
        for (final Duration jitter : jitters) {
            draws.add(jitter.toNanos());
        }
        return new RandomGenerator() {
            @Override
            public long nextLong() {
                return 0L;
            }

            @Override
            public long nextLong(final long bound) {
                final Long draw = draws.poll();
                return draw == null ? 0L : draw;
            }
        };
    }

    @ParameterizedTest
    @ValueSource(strings = {"PRIVATE-TOKEN", "JOB-TOKEN", "private-token"})
    void execute_shouldSendOnlyTheCallsToken_whenTheCallSetsAnotherCredentialHeader(final String header)
            throws Exception {
        final AtomicReference<HttpRequest> sent = new AtomicReference<>();
        final Instant now = Instant.now();
        when(delegate.execute(any())).thenAnswer(invocation -> {
            sent.set(invocation.getArgument(0));
            return RateLimitResponses.spent(HttpStatus.OK, now, now.plusSeconds(600));
        });

        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final GitLabClient client = stack.client();

            client.execute(GET_USER.withHeader(header, "user-token"));

            final HttpRequest request = sent.get();
            assertSoftly(softly -> {
                softly.assertThat(request.headers().get(header)).contains("user-token");
                softly.assertThat(request.headers().get(HttpHeaderNames.AUTHORIZATION))
                        .isEmpty();
                softly.assertThat(request.credentialKey()).startsWith("id:header:");
                softly.assertThat(client.lastRateLimit()).isEmpty();
            });
        }
    }

    @Test
    void execute_shouldNotBlockTheClient_whenACallWithAnotherCredentialHeaderWasLimited() throws Exception {
        final Instant now = Instant.now();
        when(delegate.execute(any()))
                .thenReturn(RateLimitResponses.throttled(now, now.plusSeconds(600)), RateLimitResponses.ok());

        try (final RateLimitStack stack = new RateLimitStack(delegate)) {
            final GitLabClient client = stack.client();

            final Throwable other =
                    catchThrowable(() -> client.execute(GET_USER.withHeader("PRIVATE-TOKEN", "user-token")));
            final HttpResponse own = client.execute(HttpCall.get("/projects"));

            assertSoftly(softly -> {
                softly.assertThat(other).isInstanceOf(GitLabRateLimitException.class);
                softly.assertThat(own.statusCode()).isEqualTo(HttpStatus.OK.code());
            });
            verify(delegate, times(2)).execute(any());
        }
    }

    private static HttpResponse throttledAfter60() {
        return RateLimitResponses.throttledAfter(60);
    }

    private static HttpResponse get(final RateLimitStack stack) throws IOException {
        return stack.client().execute(HttpCall.get("/user"));
    }
}
