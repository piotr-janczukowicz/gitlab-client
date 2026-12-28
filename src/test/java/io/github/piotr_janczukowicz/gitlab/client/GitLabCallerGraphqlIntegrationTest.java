package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.http.HttpMethod.POST;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.http.testsupport.AbstractGraphqlCallIntegrationTest;
import io.github.piotr_janczukowicz.http.testsupport.WireVendor;
import org.junit.jupiter.api.Test;

class GitLabCallerGraphqlIntegrationTest extends AbstractGraphqlCallIntegrationTest<GitLabClient> {

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
    }

    @Test
    void graphql_shouldRefuseAndSendNothing_whenClientAuthenticatesWithAJobToken() {
        HTTP.stub(POST, "/api/graphql", json("{}"));
        final GitLabClientConfiguration configuration = GitLabClientConfiguration.builder()
                .settings(s -> s.baseUri(HTTP.baseUri()))
                .build();

        final Throwable thrown;
        try (GitLabClient client = GitLabClients.create(
                GitLabAuthenticationProviders.jobToken("job-secret"), "gitlab-test/1.0", configuration)) {
            thrown = catchThrowable(() -> GitLabCaller.of(client).graphql());
        }

        assertSoftly(softly -> {
            softly.assertThat(thrown)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("job token")
                    .hasMessageContaining("GraphQL")
                    .hasMessageNotContaining("job-secret");
            softly.assertThat(requests()).isEmpty();
        });
    }
}
