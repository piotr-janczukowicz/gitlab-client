package io.github.piotr_janczukowicz.gitlab.client.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPage;
import io.github.piotr_janczukowicz.pagination.PageWalk;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.lang.reflect.Constructor;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

@UnitTest
class GitLabPageAccessTest {

    @Test
    void constructor_shouldRejectInstantiation_whenCalledViaReflection() throws Exception {
        final Constructor<GitLabPageAccess> constructor = GitLabPageAccess.class.getDeclaredConstructor();
        constructor.setAccessible(true);

        final Throwable thrown = catchThrowable(constructor::newInstance);

        assertThat(thrown).hasCauseInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void register_shouldThrowNullPointerException_whenTheFactoryIsNull() {
        final Throwable thrown = catchThrowable(() -> GitLabPageAccess.register(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("factory");
    }

    @Test
    void list_shouldBuildAPageWithTheGivenParts_whenCalled() {
        final PageWalk<GitLabPage<String>> walk = new PageWalk<>() {
            @Override
            public Optional<GitLabPage<String>> loadNext(final GitLabPage<String> current) {
                return Optional.empty();
            }

            @Override
            public void requireLatest(final GitLabPage<String> page) {
                // Every page is the latest one.
            }
        };

        final GitLabPage<String> page = GitLabPageAccess.list(List.of("a", "b"), walk, 3, 7);

        assertThat(page.items()).containsExactly("a", "b");
        assertThat(page.pageCount()).isEqualTo(3);
        assertThat(page.totalCount()).isEqualTo(7);
    }

    @Test
    void initialize_shouldInitializeTheType_whenItIsAccessible() {
        final Throwable thrown = catchThrowable(() -> GitLabPageAccess.initialize(GitLabPage.class));

        assertThat(thrown).isNull();
    }

    @Test
    void initialize_shouldThrowIllegalState_whenTheTypeIsNotAccessible() throws Exception {
        final Class<?> inaccessible = Class.forName("jdk.internal.misc.Unsafe");

        final Throwable thrown = catchThrowable(() -> GitLabPageAccess.initialize(inaccessible));

        assertThat(thrown).isInstanceOf(IllegalStateException.class).hasMessageContaining("jdk.internal.misc.Unsafe");
    }
}
