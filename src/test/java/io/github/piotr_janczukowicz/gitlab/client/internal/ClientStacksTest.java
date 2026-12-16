package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.http.HttpHeaderNames.ETAG;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.IF_NONE_MATCH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.gitlab.client.GitLabClientConfiguration;
import io.github.piotr_janczukowicz.http.HttpBody;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;
import io.github.piotr_janczukowicz.test.http.ScriptedTransport;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

@UnitTest
class ClientStacksTest {

    private static final URI BASE = URI.create("https://gitlab.example.test");
    private static final String ETAG_VALUE = "W/\"user-1\"";

    @Test
    void assemble_shouldNotShareCachedResponses_whenSudoDiffers() throws IOException {
        final ScriptedTransport scripted = ScriptedTransport.replying(cacheable("alice"), cacheable("bob"));

        try (DefaultGitLabClient client = client(scripted)) {
            client.execute(HttpCall.get("/user").withHeader(GitLabHeaders.SUDO, "alice"));
            client.execute(HttpCall.get("/user").withHeader(GitLabHeaders.SUDO, "bob"));
        }

        assertThat(scripted.request(1).headers().get(IF_NONE_MATCH)).isEmpty();
    }

    @Test
    void assemble_shouldRevalidateTheCachedResponse_whenSudoIsTheSame() throws IOException {
        final ScriptedTransport scripted = ScriptedTransport.replying(cacheable("alice"), notModified());

        try (DefaultGitLabClient client = client(scripted)) {
            client.execute(HttpCall.get("/user").withHeader(GitLabHeaders.SUDO, "alice"));
            client.execute(HttpCall.get("/user").withHeader(GitLabHeaders.SUDO, "alice"));
        }

        assertThat(scripted.request(1).headers().get(IF_NONE_MATCH)).contains(ETAG_VALUE);
    }

    @Test
    void assemble_shouldNotShareCachedResponses_whenSudoIsAbsentOnOneRequest() throws IOException {
        final ScriptedTransport scripted = ScriptedTransport.replying(cacheable("alice"), cacheable("admin"));

        try (DefaultGitLabClient client = client(scripted)) {
            client.execute(HttpCall.get("/user").withHeader(GitLabHeaders.SUDO, "alice"));
            client.execute(HttpCall.get("/user"));
        }

        assertThat(scripted.request(1).headers().get(IF_NONE_MATCH)).isEmpty();
    }

    @Test
    void assemble_shouldNotShareCachedResponses_whenAcceptDiffers() throws IOException {
        final ScriptedTransport scripted = ScriptedTransport.replying(cacheable("json"), cacheable("text"));

        try (DefaultGitLabClient client = client(scripted)) {
            client.execute(HttpCall.get("/user").withHeader("Accept", "application/json"));
            client.execute(HttpCall.get("/user").withHeader("Accept", "text/plain"));
        }

        assertThat(scripted.request(1).headers().get(IF_NONE_MATCH)).isEmpty();
    }

    private static DefaultGitLabClient client(final ScriptedTransport scripted) {
        final GitLabClientConfiguration configuration = GitLabClientConfiguration.builder()
                .settings(s -> s.baseUri(BASE))
                .build();
        return ClientStacks.assemble(
                        scripted.transport(),
                        AuthenticationProviders.bearer("token"),
                        "gitlab-test/1.0",
                        configuration,
                        (transport, retry, detector) -> transport)
                .build();
    }

    private static HttpResponse cacheable(final String body) {
        return new HttpResponse(
                200, HttpHeaders.of(ETAG, ETAG_VALUE), HttpBody.of(body.getBytes(StandardCharsets.UTF_8)));
    }

    private static HttpResponse notModified() {
        return new HttpResponse(304, HttpHeaders.of(ETAG, ETAG_VALUE), HttpBody.absent());
    }

    @Test
    void constructor_shouldRejectInstantiation_whenCalledViaReflection() throws Exception {
        final Constructor<ClientStacks> constructor = ClientStacks.class.getDeclaredConstructor();
        constructor.setAccessible(true);

        final Throwable thrown = catchThrowable(constructor::newInstance);

        assertThat(thrown).hasCauseInstanceOf(UnsupportedOperationException.class);
    }
}
