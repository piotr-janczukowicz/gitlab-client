package io.github.piotr_janczukowicz.gitlab.client.pagination;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.gitlab.pagination.GitLabKeysetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabOffsetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequestKind;
import io.github.piotr_janczukowicz.json.JsonTypes;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@UnitTest
class GitLabListSpecTest {

    private static final GitLabListSpec<String> OFFSET = GitLabListSpec.offset(JsonTypes.listOf(String.class));

    @Test
    void offset_shouldAcceptPagesAndRequestsWithoutParameters_whenCreated() {
        assertSoftly(softly -> {
            softly.assertThat(OFFSET.allowedKinds()).containsExactly(GitLabPageRequestKind.OFFSET);
            softly.assertThatCode(() -> OFFSET.requireSupported(GitLabPageRequest.byPage()))
                    .doesNotThrowAnyException();
            softly.assertThatCode(() -> OFFSET.requireSupported(GitLabPageRequest.none()))
                    .doesNotThrowAnyException();
        });
    }

    @Test
    void requireSupported_shouldNameTheKindAndTheAcceptedOnes_whenTheSpecDoesNotAllowIt() {
        final GitLabPageRequest keyset = GitLabKeysetRequest.of("id", "asc");

        final Throwable thrown = catchThrowable(() -> OFFSET.requireSupported(keyset));

        assertThat(thrown)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(
                        "unsupported pagination request: this list does not accept a KEYSET page request; it accepts"
                                + " [NONE, OFFSET]");
    }

    @Test
    void requireSupported_shouldRefuse_whenTheRequestIsNull() {
        final Throwable thrown = catchThrowable(() -> OFFSET.requireSupported(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class);
    }

    @Test
    void withoutPerPage_shouldRefuseAPageSizeAndSendNone_whenCreated() {
        final GitLabListSpec<String> unsized = OFFSET.withoutPerPage();
        final GitLabPageRequest sized = GitLabOffsetRequest.of(1, 20);

        final Throwable thrown = catchThrowable(() -> unsized.requireSupported(sized));

        assertSoftly(softly -> {
            softly.assertThat(thrown)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("unsupported pagination request: this list does not accept a page size");
        });
    }

    @Test
    void withMaxPerPage_shouldKeepTheOtherSettings_whenCreated() {
        final GitLabListSpec<String> keyset = GitLabListSpec.offsetAndKeyset(JsonTypes.listOf(String.class));
        final GitLabListSpec<String> capped = keyset.withoutPerPage().withMaxPerPage(30);
        final GitLabPageRequest sized = GitLabOffsetRequest.of(1, 20);

        final Throwable thrown = catchThrowable(() -> capped.requireSupported(sized));

        assertSoftly(softly -> {
            softly.assertThat(capped.allowedKinds()).isEqualTo(keyset.allowedKinds());
            softly.assertThat(thrown)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("unsupported pagination request: this list does not accept a page size");
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 101})
    void withMaxPerPage_shouldRefuse_whenTheLimitIsOutsideTheRange(final int maxPerPage) {
        final Throwable thrown = catchThrowable(() -> OFFSET.withMaxPerPage(maxPerPage));

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxPerPage");
    }

    @Test
    void offset_shouldRefuse_whenTheTypeIsNull() {
        final Throwable thrown = catchThrowable(() -> GitLabListSpec.offset(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("type");
    }
}
