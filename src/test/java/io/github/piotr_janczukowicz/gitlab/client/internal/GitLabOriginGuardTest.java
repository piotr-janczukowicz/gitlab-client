package io.github.piotr_janczukowicz.gitlab.client.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import io.github.piotr_janczukowicz.http.HttpMethod;
import io.github.piotr_janczukowicz.http.client.HttpOriginViolationException;
import io.github.piotr_janczukowicz.http.uri.ParsedUrl;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@UnitTest
class GitLabOriginGuardTest {

    private static final GitLabOriginGuard GUARD =
            new GitLabOriginGuard(GitLabApiBase.of(URI.create("https://host.example.test/gitlab")));

    @Test
    void constructor_shouldRefuse_whenApiBaseIsNull() {
        final Throwable thrown = catchThrowable(() -> new GitLabOriginGuard(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class);
    }

    @Test
    void requireTarget_shouldAllowAPost_whenTargetIsTheGraphqlEndpoint() {
        final URI uri = URI.create("https://host.example.test/gitlab/api/graphql");
        final ParsedUrl parsed = ParsedUrl.of(uri);

        final ParsedUrl allowed = GUARD.requireTarget(HttpMethod.POST, uri, parsed);

        assertThat(allowed).isSameAs(parsed);
    }

    @Test
    void requireTarget_shouldAllowAPost_whenParsedTargetIsTheGraphqlEndpoint() {
        final ParsedUrl url = ParsedUrl.of(URI.create("https://host.example.test/gitlab/api/graphql"));

        final ParsedUrl allowed = GUARD.requireTarget(HttpMethod.POST, url);

        assertThat(allowed).isSameAs(url);
    }

    @Test
    void requireTarget_shouldAllowARestTarget_whenTargetIsBelowTheApiRoot() {
        final ParsedUrl url = ParsedUrl.of(URI.create("https://host.example.test/gitlab/api/v4/projects/1"));

        final ParsedUrl allowed = GUARD.requireTarget(HttpMethod.GET, url);

        assertThat(allowed).isSameAs(url);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://other.example.test/gitlab/api/graphql",
                "http://host.example.test/gitlab/api/graphql",
                "https://host.example.test:8443/gitlab/api/graphql",
                "https://host.example.test/api/graphql",
                "https://host.example.test/gitlab/api/graphql/extra",
                "https://host.example.test/gitlab/api/v4/../graphql"
            })
    void requireTarget_shouldRefuse_whenPostTargetIsNotTheConfiguredGraphqlEndpoint(final String target) {
        final URI uri = URI.create(target);
        final ParsedUrl parsed = ParsedUrl.parse(uri);

        final Throwable thrown = catchThrowable(() -> GUARD.requireTarget(HttpMethod.POST, uri, parsed));

        assertThat(thrown).isInstanceOf(HttpOriginViolationException.class);
    }

    @Test
    void requireTarget_shouldRefuse_whenGraphqlEndpointIsRequestedWithGet() {
        final ParsedUrl url = ParsedUrl.of(URI.create("https://host.example.test/gitlab/api/graphql"));

        final Throwable thrown = catchThrowable(() -> GUARD.requireTarget(HttpMethod.GET, url));

        assertThat(thrown).isInstanceOf(HttpOriginViolationException.class);
    }

    @Test
    void requireTarget_shouldRefuse_whenParsedTargetIsNull() {
        final URI uri = URI.create("https://host.example.test/gitlab/api/graphql");

        final Throwable thrown = catchThrowable(() -> GUARD.requireTarget(HttpMethod.POST, uri, null));

        assertThat(thrown).isInstanceOf(HttpOriginViolationException.class);
    }
}
