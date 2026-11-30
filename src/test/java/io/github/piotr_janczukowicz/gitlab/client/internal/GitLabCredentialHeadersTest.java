package io.github.piotr_janczukowicz.gitlab.client.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.lang.reflect.Constructor;
import org.junit.jupiter.api.Test;

@UnitTest
class GitLabCredentialHeadersTest {

    @Test
    void names_shouldHoldTheThreeCredentialHeaders_whenRead() {
        assertThat(GitLabCredentialHeaders.NAMES)
                .containsExactlyInAnyOrder("Authorization", "PRIVATE-TOKEN", "JOB-TOKEN");
    }

    @Test
    void constructor_shouldRejectInstantiation_whenCalledViaReflection() throws Exception {
        final Constructor<GitLabCredentialHeaders> constructor = GitLabCredentialHeaders.class.getDeclaredConstructor();
        constructor.setAccessible(true);

        final Throwable thrown = catchThrowable(constructor::newInstance);

        assertThat(thrown).hasCauseInstanceOf(UnsupportedOperationException.class);
    }
}
