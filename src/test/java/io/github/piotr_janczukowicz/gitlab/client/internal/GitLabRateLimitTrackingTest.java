package io.github.piotr_janczukowicz.gitlab.client.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitListener;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitSnapshot;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.client.internal.RateLimitTracker;
import io.github.piotr_janczukowicz.testsupport.MutableClock;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import nl.altindag.log.LogCaptor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@UnitTest
@Isolated
class GitLabRateLimitTrackingTest {

    private static final Instant NOW = Instant.parse("2024-01-05T11:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void last_shouldBeEmpty_whenNothingWasObserved() {
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker(null, CLOCK);

        assertThat(tracker.last()).isEmpty();
    }

    @Test
    void observe_shouldKeepTheSnapshotWithTheTimeOfObservation_whenHeadersAreComplete() {
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker(null, CLOCK);

        tracker.observe(headers("60", "33", "1609844400", "throttle_authenticated_api"));

        assertThat(tracker.last())
                .contains(new GitLabRateLimitSnapshot(
                        "throttle_authenticated_api", 60, 33, Instant.ofEpochSecond(1_609_844_400L), NOW));
    }

    @Test
    void last_shouldReadTheQuotaOfAName_whenSeveralNamesWereSeen() {
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker(null, CLOCK);
        tracker.observe(headers("60", "33", "1609844400", "throttle_authenticated_api"));
        tracker.observe(headers("10", "9", "1609844500", "throttle_protected_paths"));

        assertSoftly(softly -> {
            softly.assertThat(tracker.last("throttle_authenticated_api")
                            .orElseThrow()
                            .remaining())
                    .isEqualTo(33);
            softly.assertThat(tracker.all()).containsOnlyKeys("throttle_authenticated_api", "throttle_protected_paths");
        });
    }

    @Test
    void observe_shouldKeepAResponseWithoutAName_whenItNamesNoThrottle() {
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker(null, CLOCK);

        tracker.observe(HttpHeaders.of(
                GitLabHeaders.RATE_LIMIT_LIMIT,
                "60",
                GitLabHeaders.RATE_LIMIT_REMAINING,
                "33",
                GitLabHeaders.RATE_LIMIT_RESET,
                "1609844400"));

        assertThat(tracker.all()).containsOnlyKeys(GitLabRateLimitSnapshot.UNKNOWN_NAME);
    }

    @Test
    void observe_shouldReplaceTheSnapshot_whenAnotherResponseArrives() {
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker(null, CLOCK);
        tracker.observe(headers("60", "33", "1609844400", "throttle_authenticated_api"));

        tracker.observe(headers("10", "9", "1609844500", "throttle_protected_paths"));

        assertThat(tracker.last())
                .hasValueSatisfying(snapshot -> assertSoftly(softly -> {
                    softly.assertThat(snapshot.name()).isEqualTo("throttle_protected_paths");
                    softly.assertThat(snapshot.remaining()).isEqualTo(9);
                }));
    }

    @Test
    void observe_shouldKeepTheLaterWindow_whenAnOlderAnswerArrivesAfterIt() {
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker(null, CLOCK);
        tracker.observe(headers("60", "1", "1609844400", "throttle_authenticated_api"));
        tracker.observe(headers("60", "59", "1609844460", "throttle_authenticated_api"));

        tracker.observe(headers("60", "2", "1609844400", "throttle_authenticated_api"));

        assertThat(tracker.last())
                .hasValueSatisfying(snapshot -> assertThat(snapshot.remaining()).isEqualTo(59));
    }

    @ParameterizedTest
    @CsvSource({"60, 32, 32", "50, 33, 33"})
    void observe_shouldReplaceTheSnapshot_whenACountOfTheSameWindowChanges(
            final String limit, final String remaining, final int expected) {
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker(null, CLOCK);
        tracker.observe(headers("60", "33", "1609844400", null));

        tracker.observe(headers(limit, remaining, "1609844400", null));

        assertThat(tracker.last())
                .hasValueSatisfying(snapshot -> assertSoftly(softly -> {
                    softly.assertThat(snapshot.remaining()).isEqualTo(expected);
                    softly.assertThat(String.valueOf(snapshot.limit())).isEqualTo(limit);
                }));
    }

    @Test
    void observe_shouldKeepTheFirstObservation_whenTheQuotaIsUnchanged() {
        final MutableClock clock = new MutableClock(NOW);
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker(null, clock);
        tracker.observe(headers("60", "33", "1609844400", null));
        clock.advance(Duration.ofSeconds(1));

        tracker.observe(headers("60", "33", "1609844400", null));

        assertThat(tracker.last())
                .hasValueSatisfying(
                        snapshot -> assertThat(snapshot.observedAt()).isEqualTo(NOW));
    }

    @Test
    void observe_shouldKeepThePreviousSnapshot_whenTheResponseHasNoRateLimitHeaders() {
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker(null, CLOCK);
        tracker.observe(headers("60", "33", "1609844400", null));

        tracker.observe(HttpHeaders.empty());

        assertThat(tracker.last())
                .hasValueSatisfying(snapshot -> assertThat(snapshot.remaining()).isEqualTo(33));
    }

    @Test
    void observe_shouldTellTheListenerOfEverySnapshot_whenOneIsConfigured() {
        final List<GitLabRateLimitSnapshot> told = new ArrayList<>();
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker(told::add, CLOCK);

        tracker.observe(headers("60", "33", "1609844400", null));
        tracker.observe(headers("60", "32", "1609844400", null));
        tracker.observe(HttpHeaders.empty());

        assertThat(told).extracting(GitLabRateLimitSnapshot::remaining).containsExactly(33, 32);
    }

    @Test
    void observe_shouldKeepWorkingAndLogTheFailure_whenTheListenerThrows() {
        final GitLabRateLimitListener failing = snapshot -> {
            throw new IllegalStateException("listener failed");
        };
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker(failing, CLOCK);

        try (LogCaptor logs = LogCaptor.forClass(RateLimitTracker.class)) {
            final Throwable thrown = catchThrowable(() -> tracker.observe(headers("60", "33", "1609844400", null)));

            assertSoftly(softly -> {
                softly.assertThat(thrown).isNull();
                softly.assertThat(tracker.last()).isPresent();
                softly.assertThat(logs.getWarnLogs()).hasSize(1);
                softly.assertThat(logs.getWarnLogs().getFirst()).contains("listener failed");
            });
        }
    }

    @Test
    void observe_shouldRefuse_whenTheHeadersAreNull() {
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker(null, CLOCK);

        final Throwable thrown = catchThrowable(() -> tracker.observe((HttpHeaders) null));

        assertThat(thrown).isInstanceOf(NullPointerException.class);
    }

    private static RateLimitTracker<GitLabRateLimitSnapshot> tracker(
            final GitLabRateLimitListener listener, final Clock clock) {
        return new RateLimitTracker<>(
                GitLabRateLimitReading.INSTANCE,
                GitLabRateLimitReading::read,
                clock,
                listener == null ? null : listener::onRateLimit);
    }

    private static HttpHeaders headers(
            final String limit, final String remaining, final String reset, final String name) {
        final List<String> pairs = new ArrayList<>(
                List.of("RateLimit-Limit", limit, "RateLimit-Remaining", remaining, "RateLimit-Reset", reset));
        if (name != null) {
            pairs.addAll(List.of("RateLimit-Name", name));
        }
        return HttpHeaders.of(pairs.toArray(String[]::new));
    }
}
