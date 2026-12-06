package io.github.piotr_janczukowicz.gitlab.pagination;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@UnitTest
class GitLabPageRequestKindTest {

    @ParameterizedTest
    @MethodSource("kinds")
    void of_shouldReturnKind_whenRequestProvided(final GitLabPageRequest request, final GitLabPageRequestKind kind) {
        assertThat(GitLabPageRequestKind.of(request)).isEqualTo(kind);
    }

    @Test
    void of_shouldThrow_whenRequestNull() {
        final Throwable thrown = catchThrowable(() -> GitLabPageRequestKind.of(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("request");
    }

    private static Stream<Arguments> kinds() {
        return Stream.of(
                Arguments.of(GitLabPageRequest.none(), GitLabPageRequestKind.NONE),
                Arguments.of(GitLabPageRequest.byPage(), GitLabPageRequestKind.PAGE),
                Arguments.of(GitLabKeysetRequest.of("id", "asc", 10), GitLabPageRequestKind.KEYSET));
    }
}
