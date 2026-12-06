package io.github.piotr_janczukowicz.gitlab.client.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

@UnitTest
class GitLabRateLimitSnapshotTest {

    private static final Instant NOW = Instant.parse("2024-01-05T11:00:00Z");

    @Test
    void isExhausted_shouldBeTrue_whenNothingRemains() {
        final GitLabRateLimitSnapshot none =
                new GitLabRateLimitSnapshot(GitLabRateLimitSnapshot.UNKNOWN_NAME, 60, 0, NOW.plusSeconds(30), NOW);
        final GitLabRateLimitSnapshot some =
                new GitLabRateLimitSnapshot(GitLabRateLimitSnapshot.UNKNOWN_NAME, 60, 1, NOW.plusSeconds(30), NOW);

        assertSoftly(softly -> {
            softly.assertThat(none.isExhausted()).isTrue();
            softly.assertThat(some.isExhausted()).isFalse();
        });
    }

    @Test
    void untilReset_shouldBeTheTimeLeft_whenTheResetIsInTheFuture() {
        final GitLabRateLimitSnapshot snapshot =
                new GitLabRateLimitSnapshot(GitLabRateLimitSnapshot.UNKNOWN_NAME, 60, 5, NOW.plusSeconds(42), NOW);

        final Duration left = snapshot.untilReset(NOW);

        assertThat(left).isEqualTo(Duration.ofSeconds(42));
    }

    @Test
    void untilReset_shouldBeZero_whenTheResetHasPassed() {
        final GitLabRateLimitSnapshot snapshot =
                new GitLabRateLimitSnapshot(GitLabRateLimitSnapshot.UNKNOWN_NAME, 60, 5, NOW.minusSeconds(10), NOW);

        final Duration left = snapshot.untilReset(NOW);

        assertThat(left).isEqualTo(Duration.ZERO);
    }

    @Test
    void constructor_shouldRefuse_whenALimitIsNegativeOrAnInstantIsNull() {
        final Throwable negative = catchThrowable(
                () -> new GitLabRateLimitSnapshot(GitLabRateLimitSnapshot.UNKNOWN_NAME, -1, 0, NOW, NOW));
        final Throwable remaining = catchThrowable(
                () -> new GitLabRateLimitSnapshot(GitLabRateLimitSnapshot.UNKNOWN_NAME, 1, -1, NOW, NOW));
        final Throwable noReset = catchThrowable(
                () -> new GitLabRateLimitSnapshot(GitLabRateLimitSnapshot.UNKNOWN_NAME, 1, 1, null, NOW));
        final Throwable noObserved = catchThrowable(
                () -> new GitLabRateLimitSnapshot(GitLabRateLimitSnapshot.UNKNOWN_NAME, 1, 1, NOW, null));

        assertSoftly(softly -> {
            softly.assertThat(negative).isInstanceOf(IllegalArgumentException.class);
            softly.assertThat(remaining).isInstanceOf(IllegalArgumentException.class);
            softly.assertThat(noReset).isInstanceOf(NullPointerException.class);
            softly.assertThat(noObserved).isInstanceOf(NullPointerException.class);
        });
    }

    @Test
    void untilReset_shouldRefuse_whenNowIsNull() {
        final GitLabRateLimitSnapshot snapshot =
                new GitLabRateLimitSnapshot(GitLabRateLimitSnapshot.UNKNOWN_NAME, 60, 5, NOW, NOW);

        final Throwable thrown = catchThrowable(() -> snapshot.untilReset(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class);
    }

    @Test
    void constructor_shouldRefuse_whenTheNameIsBlank() {
        final Throwable thrown = catchThrowable(() -> new GitLabRateLimitSnapshot(" ", 1, 1, NOW, NOW));

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("name");
    }
}
