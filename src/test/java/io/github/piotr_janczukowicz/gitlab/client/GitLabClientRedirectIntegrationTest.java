package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.http.HttpHeaderNames.ACCEPT;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.USER_AGENT;
import static io.github.piotr_janczukowicz.http.HttpMethod.GET;
import static io.github.piotr_janczukowicz.test.http.StubHttpServer.status;

import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.testsupport.client.AbstractRedirectIntegrationTest;
import io.github.piotr_janczukowicz.testsupport.client.WireOptions;
import io.github.piotr_janczukowicz.testsupport.client.WireVendor;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GitLabClientRedirectIntegrationTest extends AbstractRedirectIntegrationTest<GitLabClient> {

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
    }

    @Test
    void get_shouldSendOnlyTheStandardHeaders_whenRedirectIsCrossOrigin() throws Exception {
        OTHER.stub(GET, "/target", status(200).body(new byte[] {9}));
        HTTP.stubRedirect(onServer("/start"), OTHER.uri("/target").toString(), 301);

        GitLabCaller.of(client()).send(HttpCall.get("/start"));

        OTHER.verifyRequested(GET, "/target");
        OTHER.verifyHeader(GET, "/target", USER_AGENT, GitLabWireVendor.USER_AGENT);
        OTHER.verifyHeader(GET, "/target", ACCEPT, "application/json");
    }

    @Test
    void get_shouldDropTheConfiguredDefaultHeaders_whenRedirectIsCrossOrigin() throws Exception {
        OTHER.stub(GET, "/target", status(200).body(new byte[] {9}));
        HTTP.stubRedirect(onServer("/start"), OTHER.uri("/target").toString(), 301);
        final GitLabClient client = GitLabClients.create(
                GitLabAuthenticationProviders.jobToken("job-secret"),
                GitLabWireVendor.USER_AGENT,
                GitLabWireVendor.configurationBuilder(HTTP.baseUri(), WireOptions.defaults())
                        .defaultHeaders(HttpHeaders.of(Map.of("X-Custom", "secret")))
                        .build());

        try (client) {
            GitLabCaller.of(client).send(HttpCall.get("/start"));
        }

        HTTP.verifyHeader(GET, onServer("/start"), "X-Custom", "secret");
        OTHER.verifyRequested(GET, "/target");
        OTHER.verifyNoHeader(GET, "/target", "X-Custom");
        OTHER.verifyNoHeader(GET, "/target", "JOB-TOKEN");
    }
}
