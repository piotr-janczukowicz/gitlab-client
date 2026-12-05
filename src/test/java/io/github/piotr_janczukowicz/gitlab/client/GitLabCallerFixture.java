package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.test.http.HttpResponses.response;
import static org.mockito.Mockito.verify;

import io.github.piotr_janczukowicz.http.HttpRequest;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.HttpStatus;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import io.github.piotr_janczukowicz.test.TestClients;
import io.github.piotr_janczukowicz.test.http.HttpTransportMocks;
import io.github.piotr_janczukowicz.uri.PathTemplate;
import java.io.IOException;
import org.mockito.ArgumentCaptor;

final class GitLabCallerFixture {

    static final PathTemplate PROJECTS = PathTemplate.of("/projects");
    static final PathTemplate PROJECT = PathTemplate.of("/projects/1");
    static final PathTemplate USER = PathTemplate.of("/user");
    static final PathTemplate USERS = PathTemplate.of("/users");
    static final PathTemplate MARKDOWN = PathTemplate.of("/markdown");

    private GitLabCallerFixture() {
        throw new UnsupportedOperationException("Utility class");
    }

    static Wiring mocked() {
        final HttpTransport transport = HttpTransportMocks.mock();
        final GitLabCaller caller = TestClients.caller(transport);
        return new Wiring(transport, caller, new TestApi(caller));
    }

    static HttpResponse okResponse() {
        return response(HttpStatus.OK.code(), null);
    }

    static HttpRequest singleRequest(final HttpTransport transport) throws IOException {
        final ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(transport).execute(captor.capture());
        return captor.getValue();
    }

    record Wiring(HttpTransport transport, GitLabCaller caller, TestApi api) {}
}
