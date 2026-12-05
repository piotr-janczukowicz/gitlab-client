package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.http.HttpMethod.POST;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.testsupport.client.AbstractGraphqlCallIntegrationTest;
import io.github.piotr_janczukowicz.testsupport.client.WireVendor;
import org.junit.jupiter.api.Test;

class GitLabCallerGraphqlIntegrationTest extends AbstractGraphqlCallIntegrationTest<GitLabClient> {

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
    }

    @Test
    void graphql_shouldRefuseAndSendNothing_whenClientAuthenticatesWithAJobToken() throws Exception {
        HTTP.stub(POST, "/api/graphql", json("{}"));
        final GitLabClientConfiguration configuration =
                GitLabClientConfiguration.builder().baseUri(HTTP.baseUri()).build();

        final Throwable thrown;
        try (GitLabClient client = GitLabClients.create(
                GitLabAuthenticationProviders.jobToken("job-secret"), "gitlab-test/1.0", configuration)) {
            thrown = catchThrowable(() -> GitLabCaller.of(client).graphql());
        }

        assertSoftly(softly -> {
            softly.assertThat(thrown)
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("job token")
                    .hasMessageContaining("GraphQL")
                    .hasMessageNotContaining("job-secret");
            softly.assertThat(requests()).isEmpty();
        });
    }
}
