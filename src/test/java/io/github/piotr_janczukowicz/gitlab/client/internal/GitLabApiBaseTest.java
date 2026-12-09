package io.github.piotr_janczukowicz.gitlab.client.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import io.github.piotr_janczukowicz.gitlab.client.GitLabFlavor;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@UnitTest
class GitLabApiBaseTest {

    @ParameterizedTest
    @CsvSource({
        "https://gitlab.com,https://gitlab.com/api/v4/",
        "https://gitlab.com/,https://gitlab.com/api/v4/",
        "https://gitlab.example.test:8443,https://gitlab.example.test:8443/api/v4/",
        "https://host.example.test/gitlab,https://host.example.test/gitlab/api/v4/",
        "https://host.example.test/gitlab/,https://host.example.test/gitlab/api/v4/",
        "https://host.example.test/a/b,https://host.example.test/a/b/api/v4/",
        "https://gitlab.com/api/v4,https://gitlab.com/api/v4/",
        "https://gitlab.com/api/v4/,https://gitlab.com/api/v4/",
        "https://host.example.test/gitlab/api/v4,https://host.example.test/gitlab/api/v4/",
        "http://localhost:8080,http://localhost:8080/api/v4/"
    })
    void apiUri_shouldEndInTheApiRoot_whenInstanceRootIsGiven(final String instanceRoot, final String expected) {
        final GitLabApiBase base = GitLabApiBase.of(URI.create(instanceRoot));

        final URI apiUri = base.apiUri();

        assertThat(apiUri).hasToString(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "https://gitlab.com,https://gitlab.com/api/graphql",
        "https://gitlab.com/,https://gitlab.com/api/graphql",
        "https://gitlab.example.test:8443,https://gitlab.example.test:8443/api/graphql",
        "https://host.example.test/gitlab,https://host.example.test/gitlab/api/graphql",
        "https://host.example.test/gitlab/,https://host.example.test/gitlab/api/graphql",
        "https://gitlab.com/api/v4,https://gitlab.com/api/graphql",
        "https://gitlab.com/api/v4/,https://gitlab.com/api/graphql",
        "https://host.example.test/gitlab/api/v4,https://host.example.test/gitlab/api/graphql",
        "http://localhost:8080,http://localhost:8080/api/graphql"
    })
    void graphqlUri_shouldBeASiblingOfTheApiRoot_whenInstanceRootIsGiven(
            final String instanceRoot, final String expected) {
        final GitLabApiBase base = GitLabApiBase.of(URI.create(instanceRoot));

        final URI graphqlUri = base.graphqlUri();

        assertThat(graphqlUri).hasToString(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://my_host.example", "http://under_score:8080/gitlab"})
    void constructor_shouldRefuseAHostJavaCannotParse_whenTheNameHasAnUnderscore(final String instanceRoot) {
        final URI root = URI.create(instanceRoot);

        final Throwable thrown = catchThrowable(() -> GitLabApiBase.of(root));

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("host");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://gitlab.com?private_token=secret",
                "https://gitlab.com/gitlab?x=1",
                "https://gitlab.com#fragment",
                "https://user:secret@gitlab.com",
                "gitlab.com",
                "/gitlab",
                "ftp://gitlab.com",
                "mailto:someone@example.test",
                "https:///gitlab",
                "https:gitlab"
            })
    void of_shouldRefuse_whenInstanceRootIsNotAPlainHttpOrigin(final String instanceRoot) {
        final URI uri = URI.create(instanceRoot);

        final Throwable thrown = catchThrowable(() -> GitLabApiBase.of(uri));

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("secret");
    }

    @Test
    void of_shouldRefuse_whenInstanceRootIsNull() {
        final Throwable thrown = catchThrowable(() -> GitLabApiBase.of(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("uri");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"https://gitlab.com", "https://gitlab.com/", "https://GitLab.COM", "https://gitlab.com/api/v4"})
    void impliedFlavor_shouldBeGitlabCom_whenHostIsGitlabCom(final String instanceRoot) {
        final GitLabApiBase base = GitLabApiBase.of(URI.create(instanceRoot));

        final GitLabFlavor flavor = base.impliedFlavor();

        assertThat(flavor).isEqualTo(GitLabFlavor.GITLAB_COM);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://gitlab.example.test",
                "https://gitlab.com.evil.example",
                "https://evilgitlab.com",
                "https://www.gitlab.com",
                "https://tenant.gitlab-dedicated.example.test",
                "http://localhost:8080",
                "https://host.example.test/gitlab.com"
            })
    void impliedFlavor_shouldBeSelfManaged_whenHostIsNotGitlabCom(final String instanceRoot) {
        final GitLabApiBase base = GitLabApiBase.of(URI.create(instanceRoot));

        final GitLabFlavor flavor = base.impliedFlavor();

        assertThat(flavor).isEqualTo(GitLabFlavor.SELF_MANAGED);
    }

    @Test
    void impliedFlavor_shouldNeverInferDedicated_whenOnlyTheHostIsKnown() {
        final GitLabApiBase base = GitLabApiBase.of(URI.create("https://acme.gitlab-dedicated.com"));

        final GitLabFlavor flavor = base.impliedFlavor();

        assertThat(flavor).isNotEqualTo(GitLabFlavor.DEDICATED);
    }
}
