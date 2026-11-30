package io.github.piotr_janczukowicz.gitlab.client.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitSnapshot;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@UnitTest
class GitLabRateLimitReadingTest {

    private static final Instant NOW = Instant.parse("2024-01-05T11:00:00Z");

    @Test
    void read_shouldReadTheDocumentedHeaders_whenTheyAreAllPresent() {
        final HttpHeaders headers = HttpHeaders.of(
                "RateLimit-Limit", "60",
                "RateLimit-Remaining", "33",
                "RateLimit-Observed", "67",
                "RateLimit-Reset", "1609844400",
                "RateLimit-Name", "throttle_authenticated_api");

        final Optional<GitLabRateLimitSnapshot> snapshot = GitLabRateLimitReading.read(headers, NOW);

        assertThat(snapshot)
                .hasValueSatisfying(value -> assertSoftly(softly -> {
                    softly.assertThat(value.limit()).isEqualTo(60);
                    softly.assertThat(value.remaining()).isEqualTo(33);
                    softly.assertThat(value.resetAt()).isEqualTo(Instant.ofEpochSecond(1_609_844_400L));
                    softly.assertThat(value.name()).isEqualTo("throttle_authenticated_api");
                    softly.assertThat(value.observedAt()).isEqualTo(NOW);
                }));
    }

    @Test
    void read_shouldLeaveTheNameEmpty_whenThatHeaderIsMissingOrBlank() {
        final HttpHeaders missing =
                HttpHeaders.of("RateLimit-Limit", "60", "RateLimit-Remaining", "1", "RateLimit-Reset", "1609844400");
        final HttpHeaders blank = HttpHeaders.of(
                "RateLimit-Limit", "60",
                "RateLimit-Remaining", "1",
                "RateLimit-Reset", "1609844400",
                "RateLimit-Name", "   ");

        final Optional<GitLabRateLimitSnapshot> withoutName = GitLabRateLimitReading.read(missing, NOW);
        final Optional<GitLabRateLimitSnapshot> blankName = GitLabRateLimitReading.read(blank, NOW);

        assertSoftly(softly -> {
            softly.assertThat(withoutName)
                    .hasValueSatisfying(
                            value -> assertThat(value.name()).isEqualTo(GitLabRateLimitSnapshot.UNKNOWN_NAME));
            softly.assertThat(blankName)
                    .hasValueSatisfying(
                            value -> assertThat(value.name()).isEqualTo(GitLabRateLimitSnapshot.UNKNOWN_NAME));
        });
    }

    @Test
    void read_shouldBeEmpty_whenTheResponseCarriesNoRateLimitHeaders() {
        final Optional<GitLabRateLimitSnapshot> snapshot = GitLabRateLimitReading.read(HttpHeaders.empty(), NOW);

        assertThat(snapshot).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
        "'',1,1609844400",
        "60,'',1609844400",
        "60,1,''",
        "abc,1,1609844400",
        "60,x,1609844400",
        "60,1,soon",
        "-1,1,1609844400",
        "60,-1,1609844400",
        "60.5,1,1609844400",
        "60,1,-5"
    })
    void read_shouldBeEmpty_whenARequiredHeaderIsMissingOrUnusable(
            final String limit, final String remaining, final String reset) {
        final HttpHeaders headers =
                HttpHeaders.of("RateLimit-Limit", limit, "RateLimit-Remaining", remaining, "RateLimit-Reset", reset);

        final Optional<GitLabRateLimitSnapshot> snapshot = GitLabRateLimitReading.read(headers, NOW);

        assertThat(snapshot).isEmpty();
    }

    @Test
    void read_shouldRefuse_whenAnArgumentIsNull() {
        final Throwable noHeaders = catchThrowable(() -> GitLabRateLimitReading.read(null, NOW));
        final Throwable noInstant = catchThrowable(() -> GitLabRateLimitReading.read(HttpHeaders.empty(), null));

        assertSoftly(softly -> {
            softly.assertThat(noHeaders).isInstanceOf(NullPointerException.class);
            softly.assertThat(noInstant).isInstanceOf(NullPointerException.class);
        });
    }
}
