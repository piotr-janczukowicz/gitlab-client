package io.github.piotr_janczukowicz.gitlab.client.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitSnapshot;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.client.internal.RateLimitTracker;
import io.github.piotr_janczukowicz.http.client.internal.ServiceClient;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

@UnitTest
class GitLabRateLimitTrackingTest {

    private static final Instant NOW = Instant.parse("2024-01-05T11:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void observe_shouldKeepTheSnapshotWithTheTimeOfObservation_whenHeadersAreComplete() {
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker();

        tracker.observe(headers("60", "33", "1609844400", "throttle_authenticated_api"));

        assertThat(tracker.last())
                .contains(new GitLabRateLimitSnapshot(
                        "throttle_authenticated_api", 60, 33, Instant.ofEpochSecond(1_609_844_400L), NOW));
    }

    @Test
    void last_shouldReadTheQuotaOfAName_whenSeveralNamesWereSeen() {
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker();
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
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker();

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
    void observe_shouldKeepThePreviousSnapshot_whenTheResponseHasNoRateLimitHeaders() {
        final RateLimitTracker<GitLabRateLimitSnapshot> tracker = tracker();
        tracker.observe(headers("60", "33", "1609844400", null));

        tracker.observe(HttpHeaders.empty());

        assertThat(tracker.last())
                .hasValueSatisfying(snapshot -> assertThat(snapshot.remaining()).isEqualTo(33));
    }

    private static RateLimitTracker<GitLabRateLimitSnapshot> tracker() {
        return ServiceClient.tracker(DefaultGitLabClient.PROFILE, CLOCK, null);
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
