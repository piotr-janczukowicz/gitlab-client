package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.gitlab.GitLabHeaders.REQUEST_ID;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.piotr_janczukowicz.gitlab.client.internal.DefaultGitLabClient;
import io.github.piotr_janczukowicz.http.HttpBody;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.HttpCallEvent;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;
import io.github.piotr_janczukowicz.test.http.ScriptedTransport;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

@UnitTest
class GitLabClientCallObserverTest {

    private static final URI BASE = URI.create("https://gitlab.example.test");

    private final List<HttpCallEvent> events = new ArrayList<>();

    @Test
    void callObserver_shouldReceiveRequestIdAndStatus_whenCallSucceeds() throws Exception {
        final ScriptedTransport scripted = ScriptedTransport.replying(
                new HttpResponse(200, HttpHeaders.of(REQUEST_ID, "01HF-ABCD"), HttpBody.absent()));

        try (GitLabClient client = DefaultGitLabClient.builder(
                        scripted.transport(),
                        GitLabClientConfiguration.builder()
                                .baseUri(BASE)
                                .callObserver(events::add)
                                .build(),
                        AuthenticationProviders.bearer("token"))
                .userAgent("gitlab-test/1.0")
                .build()) {
            client.execute(HttpCall.get("/user"));
        }

        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.statusCode()).isEqualTo(200);
            assertThat(event.target()).isEqualTo("https://gitlab.example.test/api/v4/user");
            assertThat(event.responseHeader(REQUEST_ID)).contains("01HF-ABCD");
        });
    }
}
