package io.github.piotr_janczukowicz.gitlab.pagination;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.testsupport.UnitTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@UnitTest
class GitLabPageNumberRequestTest {

    @Test
    void byPage_shouldAskForTheFirstPageWithTheConfiguredSize_whenCalled() {
        final GitLabPageRequest request = GitLabPageRequest.byPage();

        assertThat(request).isEqualTo(GitLabPageNumberRequest.of(1));
    }

    @Test
    void none_shouldAskForNoPageSize_whenCalled() {
        final GitLabPageRequest request = GitLabPageRequest.none();

        assertSoftly(softly -> {
            softly.assertThat(request).isInstanceOf(GitLabNoneRequest.class);
            softly.assertThat(request.pageSize()).isNull();
        });
    }

    @Test
    void pageSize_shouldBeTheSizeOfTheRequest_whenOneWasGiven() {
        final Integer explicit = GitLabPageNumberRequest.of(2, 25).pageSize();

        assertThat(explicit).isEqualTo(25);
    }

    @Test
    void pageSize_shouldBeNull_whenNoSizeWasGiven() {
        final Integer explicit = GitLabPageNumberRequest.of(2).pageSize();

        assertThat(explicit).isNull();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void constructor_shouldRefuse_whenThePageIsBelowOne(final int page) {
        final Throwable thrown = catchThrowable(() -> GitLabPageNumberRequest.of(page));

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("page");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void constructor_shouldRefuse_whenThePageSizeIsBelowOne(final int perPage) {
        final Throwable thrown = catchThrowable(() -> GitLabPageNumberRequest.of(1, perPage));

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("pageSize");
    }

    @Test
    void kindOf_shouldNameTheKindOfEveryRequest_whenRequestsAreGiven() {
        assertSoftly(softly -> {
            softly.assertThat(GitLabPageRequestKind.of(GitLabPageRequest.none()))
                    .isEqualTo(GitLabPageRequestKind.NONE);
            softly.assertThat(GitLabPageRequestKind.of(GitLabPageRequest.byPage()))
                    .isEqualTo(GitLabPageRequestKind.PAGE);
        });
    }
}
