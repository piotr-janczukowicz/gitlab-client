package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.http.HttpHeaderNames.ACCEPT;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.AUTHORIZATION;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.USER_AGENT;
import static io.github.piotr_janczukowicz.http.HttpMethod.GET;
import static io.github.piotr_janczukowicz.http.HttpStatus.MOVED_PERMANENTLY;
import static io.github.piotr_janczukowicz.http.HttpStatus.OK;
import static io.github.piotr_janczukowicz.test.http.StubHttpServer.status;

import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProvider;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;
import io.github.piotr_janczukowicz.test.http.StubHttpServer;
import io.github.piotr_janczukowicz.testsupport.IntegrationTest;
import java.io.IOException;
import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

@IntegrationTest
class GitLabClientRedirectIntegrationTest {

    private static final String AGENT = "gitlab-test/1.0";
    private static final String START = "/api/v4/start";

    @RegisterExtension
    static final StubHttpServer API = new StubHttpServer("127.0.0.1");

    @RegisterExtension
    static final StubHttpServer OTHER = new StubHttpServer("localhost");

    @Test
    void get_shouldDropTheJobToken_whenRedirectIsCrossOrigin() throws IOException {
        redirectAcross();

        get(GitLabAuthenticationProviders.jobToken("job-secret"), HttpHeaders.empty());

        API.verifyHeader(GET, START, "JOB-TOKEN", "job-secret");
        OTHER.verifyRequested(GET, "/target");
        OTHER.verifyNoHeader(GET, "/target", "JOB-TOKEN");
        OTHER.verifyNoHeader(GET, "/target", AUTHORIZATION);
    }

    @Test
    void get_shouldDropThePrivateToken_whenRedirectIsCrossOrigin() throws IOException {
        redirectAcross();

        get(AuthenticationProviders.header("PRIVATE-TOKEN", "pat-secret"), HttpHeaders.empty());

        API.verifyHeader(GET, START, "PRIVATE-TOKEN", "pat-secret");
        OTHER.verifyRequested(GET, "/target");
        OTHER.verifyNoHeader(GET, "/target", "PRIVATE-TOKEN");
        OTHER.verifyNoHeader(GET, "/target", AUTHORIZATION);
    }

    @Test
    void get_shouldDropTheBearerTokenAndSudo_whenRedirectIsCrossOrigin() throws IOException {
        redirectAcross();

        get(GitLabAuthenticationProviders.personalToken("pat-secret"), HttpHeaders.of("Sudo", "alice"));

        API.verifyHeader(GET, START, AUTHORIZATION, "Bearer pat-secret");
        API.verifyHeader(GET, START, "Sudo", "alice");
        OTHER.verifyRequested(GET, "/target");
        OTHER.verifyNoHeader(GET, "/target", AUTHORIZATION);
        OTHER.verifyNoHeader(GET, "/target", "Sudo");
        OTHER.verifyHeader(GET, "/target", USER_AGENT, AGENT);
        OTHER.verifyHeader(GET, "/target", ACCEPT, "application/json");
    }

    @Test
    void get_shouldDropExtraDefaultHeaders_whenRedirectIsCrossOrigin() throws IOException {
        redirectAcross();
        final GitLabClientConfiguration configuration = GitLabClientConfiguration.builder()
                .baseUri(URI.create(API.baseUri() + "/"))
                .defaultHeaders(HttpHeaders.of(Map.of("X-Custom", "secret")))
                .build();

        try (GitLabClient client =
                GitLabClients.create(GitLabAuthenticationProviders.jobToken("job-secret"), AGENT, configuration)) {
            client.execute(HttpCall.get("/start"));
        }

        API.verifyHeader(GET, START, "X-Custom", "secret");
        OTHER.verifyNoHeader(GET, "/target", "X-Custom");
        OTHER.verifyNoHeader(GET, "/target", "JOB-TOKEN");
    }

    private static void redirectAcross() {
        OTHER.stub(GET, "/target", status(OK).body(new byte[] {9}));
        API.stubRedirect(START, OTHER.uri("/target").toString(), MOVED_PERMANENTLY.code());
    }

    private static void get(final AuthenticationProvider auth, final HttpHeaders overlay) throws IOException {
        try (GitLabClient client = GitLabClients.create(
                auth,
                AGENT,
                GitLabClientConfiguration.builder()
                        .baseUri(URI.create(API.baseUri() + "/"))
                        .build())) {
            client.execute(HttpCall.get("/start").withHeaders(overlay));
        }
    }
}
