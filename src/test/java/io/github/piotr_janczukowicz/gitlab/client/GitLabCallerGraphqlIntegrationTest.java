package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.http.HttpHeaderNames.CONTENT_TYPE;
import static io.github.piotr_janczukowicz.http.HttpMethod.POST;
import static io.github.piotr_janczukowicz.test.http.StubHttpServer.status;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.http.HttpBody;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.MultipartFormData;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.HttpOriginViolationException;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;
import io.github.piotr_janczukowicz.test.http.StubHttpServer;
import io.github.piotr_janczukowicz.testsupport.IntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

@IntegrationTest
class GitLabCallerGraphqlIntegrationTest {

    private static final String ANSWER = "{\"data\":{\"currentUser\":{\"id\":\"gid://gitlab/User/1\"}}}";
    private static final String DOCUMENT = "{\"query\":\"{ currentUser { id } }\"}";

    @RegisterExtension
    static final StubHttpServer HTTP = new StubHttpServer();

    @Test
    void graphql_shouldPostTheJsonDocumentToTheGraphqlEndpoint_whenBodyIsAdded() throws IOException {
        HTTP.stub(POST, "/api/graphql", json(ANSWER));

        final HttpResponse response;
        try (GitLabClient client = client(HTTP.baseUri())) {
            final GitLabCaller caller = GitLabCaller.of(client);
            final HttpCall call = caller.json(caller.graphql(), Map.of("query", "{ currentUser { id } }"));
            response = caller.send(call);
        }

        assertSoftly(softly -> {
            softly.assertThat(response.body()).isEqualTo(HttpBody.of(ANSWER.getBytes(StandardCharsets.UTF_8)));
            HTTP.verifyBody(POST, "/api/graphql", DOCUMENT);
            HTTP.verifyHeader(POST, "/api/graphql", CONTENT_TYPE, "application/json");
            HTTP.verifyHeader(POST, "/api/graphql", "Authorization", "Bearer token");
            HTTP.verifyRequested(POST, "/api/graphql", 1);
        });
    }

    @Test
    void graphql_shouldKeepTheSubPathOfTheInstance_whenInstanceRunsUnderARelativeUrlRoot() throws IOException {
        HTTP.stub(POST, "/gitlab/api/graphql", json(ANSWER));

        try (GitLabClient client = client(HTTP.uri("/gitlab"))) {
            final GitLabCaller caller = GitLabCaller.of(client);
            caller.send(caller.json(caller.graphql(), Map.of("query", "{ currentUser { id } }")));
        }

        HTTP.verifyRequested(POST, "/gitlab/api/graphql", 1);
    }

    @Test
    void graphql_shouldPostTheMultipartDocument_whenFormIsAdded() throws IOException {
        HTTP.stub(POST, "/api/graphql", json(ANSWER));
        final MultipartFormData form = MultipartFormData.builder()
                .text("operations", DOCUMENT)
                .file("0", "a.txt", "text/plain", "content".getBytes(StandardCharsets.UTF_8))
                .build("test-boundary");
        final byte[] expectedBody = form.body().mapBytes(bytes -> bytes, () -> new byte[0]);

        try (GitLabClient client = client(HTTP.baseUri())) {
            final GitLabCaller caller = GitLabCaller.of(client);
            caller.send(caller.multipart(caller.graphql(), form));
        }

        assertSoftly(softly -> {
            HTTP.verifyBody(POST, "/api/graphql", expectedBody);
            HTTP.verifyHeader(POST, "/api/graphql", CONTENT_TYPE, form.contentType());
        });
    }

    @Test
    void send_shouldRefuseTheCall_whenGraphqlTargetIsAnotherHost() {
        HTTP.stub(POST, "/api/graphql", json(ANSWER));
        final URI foreignUri = URI.create("http://127.0.0.2:" + HTTP.baseUri().getPort() + "/api/graphql");
        final HttpCall foreign = HttpCall.of(POST, foreignUri);

        final Throwable thrown;
        try (GitLabClient client = client(HTTP.baseUri())) {
            final GitLabCaller caller = GitLabCaller.of(client);
            thrown = catchThrowable(() -> caller.send(foreign));
        }

        assertThat(thrown).isInstanceOf(HttpOriginViolationException.class);
        HTTP.verifyRequested(POST, "/api/graphql", 0);
    }

    @Test
    void graphql_shouldRefuseAndSendNothing_whenClientAuthenticatesWithAJobToken() throws IOException {
        HTTP.stub(POST, "/api/graphql", json(ANSWER));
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
            HTTP.verifyRequested(POST, "/api/graphql", 0);
        });
    }

    private static GitLabClient client(final URI baseUri) {
        final GitLabClientConfiguration configuration =
                GitLabClientConfiguration.builder().baseUri(baseUri).build();
        return GitLabClients.create(AuthenticationProviders.bearer("token"), "gitlab-test/1.0", configuration);
    }

    private static StubHttpServer.StubResponse json(final String body) {
        return status(200).header(CONTENT_TYPE, "application/json").body(body.getBytes(StandardCharsets.UTF_8));
    }
}
