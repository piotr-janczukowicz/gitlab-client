package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.gitlab.client.GitLabCallerFixture.PROJECT;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabCallerFixture.PROJECTS;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabCallerFixture.USER;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabCallerFixture.USERS;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabCallerFixture.okResponse;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabCallerFixture.singleRequest;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.ACCEPT;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.CONTENT_TYPE;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.LOCATION;
import static io.github.piotr_janczukowicz.test.http.HttpResponses.ok;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPage;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageNumberRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.http.HttpBody;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.HttpMethod;
import io.github.piotr_janczukowicz.http.HttpRequest;
import io.github.piotr_janczukowicz.http.HttpStatus;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import io.github.piotr_janczukowicz.json.JsonTypes;
import io.github.piotr_janczukowicz.test.http.HttpResponses;
import io.github.piotr_janczukowicz.test.model.TestUser;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import io.github.piotr_janczukowicz.uri.PathTemplate;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;

@UnitTest
class GitLabResourceApiTest {

    private static final PathTemplate ARCHIVE = PathTemplate.of("/projects/1/repository/archive");
    private static final PathTemplate USER_EMAILS = PathTemplate.of("/user/emails");

    private final GitLabCallerFixture.Wiring wiring = GitLabCallerFixture.mocked();
    private final HttpTransport transport = wiring.transport();
    private final GitLabCaller caller = wiring.caller();
    private final TestApi api = wiring.api();

    @Test
    void list_shouldMergeOverlayHeaders_whenOptionsProvideAccept() throws Exception {
        when(transport.execute(any())).thenReturn(ok("[]"));

        api.list(
                USERS,
                Map.of(),
                GitLabPageRequest.byPage(),
                GitLabListSpec.pages(JsonTypes.listOf(Object.class)),
                HttpHeaders.of(ACCEPT, "application/json", GitLabHeaders.SUDO, "alice"));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.headers().get(ACCEPT)).contains("application/json");
            softly.assertThat(request.headers().get(GitLabHeaders.SUDO)).contains("alice");
        });
    }

    @Test
    void list_shouldThrow_whenPathNull() {
        final GitLabPageRequest request = GitLabPageRequest.byPage();
        final GitLabListSpec<Object> spec = GitLabListSpec.pages(JsonTypes.listOf(Object.class));

        final Throwable thrown = catchThrowable(() -> api.list(null, Map.of(), request, spec, HttpHeaders.empty()));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("path");
    }

    @Test
    void list_shouldThrow_whenRequestNull() {
        final GitLabListSpec<Object> spec = GitLabListSpec.pages(JsonTypes.listOf(Object.class));

        final Throwable thrown = catchThrowable(() -> api.list(USERS, Map.of(), null, spec, HttpHeaders.empty()));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("request");
    }

    @Test
    void list_shouldThrow_whenSpecNull() {
        final GitLabPageRequest request = GitLabPageRequest.byPage();

        final Throwable thrown = catchThrowable(
                () -> api.list(USERS, Map.of(), request, (GitLabListSpec<String>) null, HttpHeaders.empty()));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("spec");
    }

    @Test
    void constructor_shouldThrow_whenCallerNull() {
        final Throwable thrown = catchThrowable(() -> new TestApi(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("caller");
    }

    @Test
    void decode_shouldDecodeJson_whenClassProvided() throws Exception {
        when(transport.execute(any())).thenReturn(ok("{\"id\":1,\"username\":\"alice\"}"));

        final TestUser user = caller.fetch(HttpCall.get("/users/1"), TestUser.class);

        assertThat(user).isEqualTo(TestUser.ALICE);
    }

    @Test
    void decode_shouldDecodeJsonArray_whenTypeReferenceProvided() throws Exception {
        when(transport.execute(any())).thenReturn(ok("[]"));

        final List<TestUser> users = caller.fetch(HttpCall.get("/users"), JsonTypes.listOf(TestUser.class));

        assertThat(users).isEmpty();
    }

    @Test
    void delete_shouldSendJsonContentType_whenBodyPresent() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());
        final Map<String, Object> body = Map.of("emails", List.of("a@b.c"));

        caller.send(caller.json(api.delete(USER_EMAILS), body));

        assertThat(singleRequest(transport).headers().get(CONTENT_TYPE)).contains("application/json");
    }

    @Test
    void patch_shouldSendEncodedJsonBody_whenValueProvided() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());
        record Project(String defaultBranch) {}

        caller.send(caller.json(api.patch(PROJECT), new Project("main")));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.headers().get(CONTENT_TYPE)).contains("application/json");
            softly.assertThat(new String(
                            request.body().mapBytes(bytes -> bytes, () -> new byte[0]), StandardCharsets.UTF_8))
                    .isEqualTo("{\"default_branch\":\"main\"}");
        });
    }

    @Test
    void get_shouldSendOverlayHeaders_whenOverlayHeadersProvided() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());

        caller.send(api.get(PROJECT).withHeaders(HttpHeaders.of(ACCEPT, "text/plain", GitLabHeaders.SUDO, "alice")));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.headers().get(ACCEPT)).contains("text/plain");
            softly.assertThat(request.headers().get(GitLabHeaders.SUDO)).contains("alice");
        });
    }

    @Test
    void get_shouldOmitJsonContentType_whenNoBody() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());

        caller.send(api.get(USER));

        assertThat(singleRequest(transport).headers().get(CONTENT_TYPE)).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("absentBodyCalls")
    void request_shouldOmitJsonContentType_whenBodyAbsent(final RequestCall requestCall) throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());

        requestCall.execute(api, caller);

        assertThat(singleRequest(transport).headers().get(CONTENT_TYPE)).isEmpty();
    }

    @Test
    void post_shouldThrow_whenBodyNull() {
        final Throwable thrown = catchThrowable(() -> caller.json(api.post(PROJECTS), null));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("value");
    }

    @Test
    void post_shouldSendRawBodyAndOverlay_whenHttpBodyAndHeadersGiven() throws Exception {
        when(transport.execute(any())).thenReturn(ok("<p>ok</p>"));
        final HttpBody body = HttpBody.of("Hello".getBytes(StandardCharsets.UTF_8));
        final HttpHeaders overlay = HttpHeaders.of(CONTENT_TYPE, "text/plain");

        caller.send(api.post(PathTemplate.of("/markdown")).withBody(body).withHeaders(overlay));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.method()).isEqualTo(HttpMethod.POST);
            softly.assertThat(request.uri().toString()).endsWith("/api/v4/markdown");
            softly.assertThat(request.headers().get(CONTENT_TYPE)).contains("text/plain");
            softly.assertThat(request.body().mapBytes(bytes -> bytes, () -> new byte[0]))
                    .isEqualTo("Hello".getBytes(StandardCharsets.UTF_8));
        });
    }

    @Test
    void post_shouldSendQueryAndJson_whenObjectBodyAndQueryGiven() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());

        caller.send(caller.json(api.post(PROJECTS).withQuery(Map.of("dry_run", "true")), Map.of("name", "demo")));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.uri().toString()).contains("dry_run=true");
            softly.assertThat(request.headers().get(CONTENT_TYPE)).contains("application/json");
        });
    }

    @Test
    void location_shouldReturnLocation_whenResponseIsFound() throws Exception {
        when(transport.execute(any()))
                .thenReturn(HttpResponses.of(
                        HttpStatus.FOUND.code(),
                        Map.of(LOCATION, List.of("https://storage.example.test/archive.tar.gz")),
                        HttpBody.absent()));

        final URI location = caller.location(api.get(ARCHIVE));

        assertThat(location).hasToString("https://storage.example.test/archive.tar.gz");
    }

    @ParameterizedTest
    @MethodSource("emptySuccessBodies")
    void findText_shouldReturnEmptyText_whenSuccessBodyIsEmpty(final HttpBody body) throws Exception {
        when(transport.execute(any())).thenReturn(HttpResponses.of(HttpStatus.OK.code(), Map.of(), body));

        final Optional<String> text = api.textIfFound(api.get(PROJECT).withHeader(ACCEPT, "text/plain"));

        assertThat(text).contains("");
    }

    @Test
    void findText_shouldDecodeWithCharset_whenContentTypeNamesCharset() throws Exception {
        when(transport.execute(any()))
                .thenReturn(HttpResponses.of(
                        HttpStatus.OK.code(),
                        Map.of(CONTENT_TYPE, List.of("text/plain; charset=ISO-8859-1")),
                        HttpBody.of("café".getBytes(StandardCharsets.ISO_8859_1))));

        final Optional<String> text = api.textIfFound(api.get(PROJECT));

        assertThat(text).contains("café");
    }

    @Test
    void findText_shouldReturnEmpty_whenResponseIsNotFound() throws Exception {
        when(transport.execute(any()))
                .thenReturn(HttpResponses.of(HttpStatus.NOT_FOUND.code(), Map.of(), HttpBody.absent()));

        assertThat(api.textIfFound(api.get(PROJECT))).isEmpty();
    }

    @Test
    void findText_shouldSendTheCallAsGiven_whenAcceptIsSet() throws Exception {
        when(transport.execute(any()))
                .thenReturn(HttpResponses.of(
                        HttpStatus.OK.code(), Map.of(), HttpBody.of("diff".getBytes(StandardCharsets.UTF_8))));

        final Optional<String> text = api.textIfFound(api.get(PROJECT).withHeader(ACCEPT, "text/x-diff"));

        final ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(transport).execute(captor.capture());
        assertSoftly(softly -> {
            softly.assertThat(text).contains("diff");
            softly.assertThat(captor.getValue().headers().get(ACCEPT)).contains("text/x-diff");
        });
    }

    @Test
    void listValues_shouldReturnTheFirstPage_whenTheResponseIsAList() throws Exception {
        when(transport.execute(any()))
                .thenReturn(HttpResponses.of(
                        HttpStatus.OK.code(), Map.of(), HttpBody.of("[\"a\",\"b\"]".getBytes(StandardCharsets.UTF_8))));

        final GitLabPage<String> page = api.values(
                PROJECTS,
                Map.of(),
                GitLabPageNumberRequest.of(1, 10),
                GitLabListSpec.pages(JsonTypes.listOf(String.class)));

        assertThat(page.items()).containsExactly("a", "b");
    }

    @Test
    void list_shouldReturnTheFirstPage_whenGivenASpecWithoutHeaders() throws Exception {
        when(transport.execute(any()))
                .thenReturn(HttpResponses.of(
                        HttpStatus.OK.code(), Map.of(), HttpBody.of("[\"a\",\"b\"]".getBytes(StandardCharsets.UTF_8))));

        final GitLabPage<String> page = api.list(
                PROJECTS,
                Map.of(),
                GitLabPageNumberRequest.of(1, 10),
                GitLabListSpec.pages(JsonTypes.listOf(String.class)));

        final HttpRequest sent = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(page.items()).containsExactly("a", "b");
            softly.assertThat(sent.uri().toString()).contains("page=1").contains("per_page=10");
        });
    }

    @Test
    void list_shouldThrow_whenSpecNullWithoutHeaders() {
        final Throwable thrown = catchThrowable(
                () -> api.list(PROJECTS, Map.of(), GitLabPageRequest.byPage(), (GitLabListSpec<String>) null));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("spec");
    }

    @Test
    void fetchText_shouldDecodeWithCharset_whenContentTypeNamesCharset() throws Exception {
        when(transport.execute(any()))
                .thenReturn(HttpResponses.of(
                        HttpStatus.OK.code(),
                        Map.of(CONTENT_TYPE, List.of("text/plain; charset=ISO-8859-1")),
                        HttpBody.of("café".getBytes(StandardCharsets.ISO_8859_1))));

        final String text = api.text(api.get(PROJECT));

        assertThat(text).isEqualTo("café");
    }

    @ParameterizedTest
    @MethodSource("emptySuccessBodies")
    void fetchText_shouldReturnEmptyText_whenSuccessBodyIsEmpty(final HttpBody body) throws Exception {
        when(transport.execute(any())).thenReturn(HttpResponses.of(HttpStatus.OK.code(), Map.of(), body));

        assertThat(api.text(api.get(PROJECT))).isEmpty();
    }

    @Test
    void fetchText_shouldThrow_whenCallNull() {
        final Throwable thrown = catchThrowable(() -> api.text(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("call");
    }

    private static Stream<HttpBody> emptySuccessBodies() {
        return Stream.of(HttpBody.of(new byte[0]), HttpBody.absent());
    }

    private static Stream<RequestCall> absentBodyCalls() {
        return Stream.of(
                (api, caller) -> caller.send(api.get(USER)),
                (api, caller) -> caller.send(api.delete(PROJECT)),
                (api, caller) -> caller.send(api.post(PROJECTS)),
                (api, caller) -> caller.send(api.put(PROJECT)),
                (api, caller) -> caller.send(api.patch(PROJECT)));
    }

    @FunctionalInterface
    interface RequestCall {
        void execute(TestApi api, GitLabCaller caller) throws Exception;
    }
}
