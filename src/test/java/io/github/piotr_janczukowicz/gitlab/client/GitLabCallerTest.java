package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.gitlab.client.GitLabCallerFixture.MARKDOWN;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabCallerFixture.PROJECTS;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabCallerFixture.USER;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabCallerFixture.USERS;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabCallerFixture.okResponse;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabCallerFixture.singleRequest;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.ACCEPT;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.CONTENT_TYPE;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.LOCATION;
import static io.github.piotr_janczukowicz.test.TestClients.GITLAB_BASE;
import static io.github.piotr_janczukowicz.test.http.HttpResponses.ok;
import static io.github.piotr_janczukowicz.test.http.HttpResponses.response;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabApiException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabForbiddenException;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabKeysetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageNumberRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequestKind;
import io.github.piotr_janczukowicz.http.HttpBody;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.HttpMethod;
import io.github.piotr_janczukowicz.http.HttpRequest;
import io.github.piotr_janczukowicz.http.HttpStatus;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProvider;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import io.github.piotr_janczukowicz.json.JsonCodec;
import io.github.piotr_janczukowicz.json.JsonType;
import io.github.piotr_janczukowicz.json.JsonTypes;
import io.github.piotr_janczukowicz.json.jackson.JacksonJsonCodec;
import io.github.piotr_janczukowicz.json.jackson.JsonMappers;
import io.github.piotr_janczukowicz.test.TestClients;
import io.github.piotr_janczukowicz.test.http.HttpResponses;
import io.github.piotr_janczukowicz.test.model.TestUser;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import io.github.piotr_janczukowicz.uri.PathTemplate;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

@UnitTest
class GitLabCallerTest {

    private static final PathTemplate USERS_ALICE = PathTemplate.of("/users/1");
    private static final PathTemplate USERS_MISSING = PathTemplate.of("/users/404");
    private static final PathTemplate MEMBER = PathTemplate.of("/projects/1/members/2");
    private static final PathTemplate COMMITS = PathTemplate.of("/projects/1/repository/commits");
    private static final PathTemplate MERGES = PathTemplate.of("/merges");
    private static final PathTemplate MOVED = PathTemplate.of("/moved");
    private static final PathTemplate SEARCH = PathTemplate.of("/search");
    private static final PathTemplate SETTINGS = PathTemplate.of("/application/settings");
    private static final String ALICE = "{\"id\":1,\"username\":\"alice\"}";

    private final GitLabCallerFixture.Wiring wiring = GitLabCallerFixture.mocked();
    private final HttpTransport transport = wiring.transport();
    private final GitLabCaller caller = wiring.caller();
    private final TestApi api = wiring.api();

    @Test
    void get_shouldSendGetWithoutJsonContentType_whenNoBody() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());

        caller.send(api.get(USER));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.method()).isEqualTo(HttpMethod.GET);
            softly.assertThat(request.uri().toString()).endsWith("/api/v4/user");
            softly.assertThat(request.headers().get(CONTENT_TYPE)).isEmpty();
        });
    }

    @Test
    void get_shouldExpandTemplate_whenPlaceholdersProvided() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());
        final PathTemplate path = PathTemplate.of("/projects/{id}/issues/{iid}");

        caller.send(api.get(path, "group/project", 3));

        assertThat(singleRequest(transport).uri().getRawPath()).isEqualTo("/api/v4/projects/group%2Fproject/issues/3");
    }

    @Test
    void send_shouldUseAbsoluteApiUri_whenCallTargetsAbsoluteUri() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());
        final URI uri = URI.create("https://gitlab.com/api/v4/user");

        caller.send(HttpCall.get(uri));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.method()).isEqualTo(HttpMethod.GET);
            softly.assertThat(request.uri()).isEqualTo(uri);
        });
    }

    @Test
    void post_shouldExpandTemplate_whenNoPlaceholders() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());

        caller.send(api.post(MARKDOWN));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.method()).isEqualTo(HttpMethod.POST);
            softly.assertThat(request.uri().getPath()).isEqualTo("/api/v4/markdown");
        });
    }

    @Test
    void put_shouldExpandTemplate_whenPlaceholdersProvided() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());
        final PathTemplate path = PathTemplate.of("/projects/{id}/star");

        caller.send(api.put(path, 7));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.method()).isEqualTo(HttpMethod.PUT);
            softly.assertThat(request.uri().getPath()).isEqualTo("/api/v4/projects/7/star");
        });
    }

    @Test
    void patch_shouldExpandTemplate_whenPlaceholdersProvided() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());
        final PathTemplate path = PathTemplate.of("/projects/{id}");

        caller.send(api.patch(path, 7));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.method()).isEqualTo(HttpMethod.PATCH);
            softly.assertThat(request.uri().getPath()).isEqualTo("/api/v4/projects/7");
        });
    }

    @Test
    void delete_shouldExpandTemplate_whenPlaceholdersProvided() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());
        final PathTemplate path = PathTemplate.of("/projects/{id}");

        caller.send(api.delete(path, 7));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.method()).isEqualTo(HttpMethod.DELETE);
            softly.assertThat(request.uri().getPath()).isEqualTo("/api/v4/projects/7");
        });
    }

    @Test
    void post_shouldEncodeJsonAndSetContentType_whenJsonCalled() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());

        caller.send(caller.json(api.post(PROJECTS), Map.of("name", "demo")));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.method()).isEqualTo(HttpMethod.POST);
            softly.assertThat(request.headers().get(CONTENT_TYPE)).contains("application/json");
            softly.assertThat(request.body().mapBytes(bytes -> new String(bytes, StandardCharsets.UTF_8), () -> ""))
                    .contains("demo");
        });
    }

    @Test
    void body_shouldSendRawBytesWithoutJsonContentType_whenCalled() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());
        final HttpBody body = HttpBody.of("raw".getBytes(StandardCharsets.UTF_8));

        caller.send(api.post(MARKDOWN).withBody(body).withHeader(CONTENT_TYPE, "text/plain"));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.body().mapBytes(bytes -> new String(bytes, StandardCharsets.UTF_8), () -> ""))
                    .isEqualTo("raw");
            softly.assertThat(request.headers().get(CONTENT_TYPE)).contains("text/plain");
        });
    }

    @Test
    void headers_shouldMergeAfterJson_whenOverlayReplacesContentType() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());

        caller.send(caller.json(api.post(MARKDOWN), Map.of("text", "hi"))
                .withHeaders(HttpHeaders.of(CONTENT_TYPE, "text/plain", ACCEPT, "text/html")));

        final HttpRequest request = singleRequest(transport);
        assertSoftly(softly -> {
            softly.assertThat(request.headers().get(CONTENT_TYPE)).contains("text/plain");
            softly.assertThat(request.headers().get(ACCEPT)).contains("text/html");
        });
    }

    @Test
    void query_shouldAppendSingleValuedParameters_whenCalled() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());

        caller.send(api.get(USER).withQuery(Map.of("state", "opened")));

        assertThat(singleRequest(transport).uri().toString()).contains("state=opened");
    }

    @Test
    void queryValues_shouldAppendRepeatedParameters_whenCalled() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());

        caller.send(api.get(SEARCH).withQueryValues(Map.of("q", List.of("a", "b"))));

        assertThat(singleRequest(transport).uri().toString()).contains("q=a").contains("q=b");
    }

    @Test
    void list_shouldSendRepeatedValues_whenQueryValuesRepeat() throws Exception {
        when(transport.execute(any())).thenReturn(ok("[]"));

        caller.list(
                api.get(PROJECTS).withQueryValues(Map.of("labels", List.of("a", "b"), "empty", List.of())),
                GitLabPageNumberRequest.of(1, 1),
                GitLabListSpec.pages(JsonTypes.listOf(Object.class)));

        assertThat(singleRequest(transport).uri().toString())
                .contains("labels=a")
                .contains("labels=b")
                .doesNotContain("empty=");
    }

    @Test
    void graphql_shouldPostToTheGraphqlEndpoint_whenCalled() {
        try (GitLabClient client = TestClients.client(transport)) {
            final HttpCall call = GitLabCaller.of(client).graphql();

            assertSoftly(softly -> {
                softly.assertThat(call.method()).isEqualTo(HttpMethod.POST);
                softly.assertThat(call.target())
                        .isEqualTo(new HttpCall.AbsoluteUri(URI.create("https://gitlab.com/api/graphql")));
            });
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"JOB-TOKEN", "job-token", "Job-Token"})
    void graphql_shouldRefuse_whenAGenericProviderSendsTheJobTokenHeaderInAnyCase(final String header) {
        final GitLabClient client = TestGitLabClients.raw(
                transport, TestClients.configuration(GITLAB_BASE), AuthenticationProviders.header(header, "secret"));

        final Throwable thrown = catchThrowable(() -> GitLabCaller.of(client).graphql());

        assertThat(thrown).isInstanceOf(IllegalStateException.class).hasMessageNotContaining("secret");
    }

    @Test
    void graphql_shouldReturnTheCall_whenTheProviderIsNotAJobToken() {
        final List<AuthenticationProvider> providers = List.of(
                GitLabAuthenticationProviders.personalToken("secret"),
                GitLabAuthenticationProviders.oauth("secret"),
                AuthenticationProviders.none());

        for (final AuthenticationProvider provider : providers) {
            final GitLabClient client =
                    TestGitLabClients.raw(transport, TestClients.configuration(GITLAB_BASE), provider);

            assertThat(GitLabCaller.of(client).graphql().method()).isEqualTo(HttpMethod.POST);
        }
    }

    @Test
    void list_shouldDecodeEveryPageWithTheCodecOfTheCaller_whenItIsNotTheDefault() throws Exception {
        when(transport.execute(any())).thenReturn(HttpResponses.ok("[1]"));
        final AtomicInteger decoded = new AtomicInteger();
        final JsonCodec codec = new JacksonJsonCodec(JsonMappers.snakeCase().build());
        final JsonCodec counting = new JsonCodec() {
            @Override
            public byte[] encode(final Object value) {
                return codec.encode(value);
            }

            @Override
            public <T> T decode(final byte[] json, final Class<T> type) {
                decoded.incrementAndGet();
                return codec.decode(json, type);
            }

            @Override
            public <T> T decode(final byte[] json, final JsonType<T> type) {
                decoded.incrementAndGet();
                return codec.decode(json, type);
            }
        };

        try (GitLabClient client = TestClients.client(transport)) {
            new GitLabCaller(client, counting)
                    .list(
                            HttpCall.get("/numbers"),
                            GitLabPageRequest.byPage(),
                            GitLabListSpec.pages(JsonTypes.listOf(Integer.class)));
        }

        assertThat(decoded).hasValue(1);
    }

    @Test
    void pageParameters_shouldBindPageAndPerPage_whenPageRequest() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());

        caller.send(caller.pageParameters(
                api.get(COMMITS).withQuery(Map.of("ref_name", "main")),
                GitLabPageNumberRequest.of(2, 10),
                Set.of(GitLabPageRequestKind.PAGE)));

        final String uri = singleRequest(transport).uri().toString();
        assertThat(uri).contains("ref_name=main").contains("page=2").contains("per_page=10");
    }

    @Test
    void pageParameters_shouldThrow_whenKindNotAllowed() {
        final Throwable thrown = catchThrowable(() -> caller.pageParameters(
                api.get(COMMITS), GitLabKeysetRequest.of("id", "asc"), Set.of(GitLabPageRequestKind.PAGE)));

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("KEYSET");
    }

    @Test
    void pageParameters_shouldThrow_whenKindsNull() {
        final Throwable thrown =
                catchThrowable(() -> caller.pageParameters(api.get(COMMITS), GitLabPageRequest.byPage(), null));

        assertThat(thrown).isInstanceOf(NullPointerException.class);
    }

    @Test
    void fetch_shouldDecodeClass_whenOk() throws Exception {
        when(transport.execute(any())).thenReturn(ok(ALICE));

        final TestUser user = caller.fetch(api.get(USERS_ALICE), TestUser.class);

        assertThat(user).isEqualTo(TestUser.ALICE);
    }

    @Test
    void fetch_shouldDecodeTypeReference_whenOk() throws Exception {
        when(transport.execute(any())).thenReturn(ok("[" + ALICE + "]"));

        final List<TestUser> users = caller.fetch(api.get(USERS), JsonTypes.listOf(TestUser.class));

        assertThat(users).containsExactly(TestUser.ALICE);
    }

    @Test
    void find_shouldReturnValue_whenOk() throws Exception {
        when(transport.execute(any())).thenReturn(ok(ALICE));

        final Optional<TestUser> user = caller.find(api.get(USERS_ALICE), TestUser.class);

        assertThat(user).contains(TestUser.ALICE);
    }

    @Test
    void find_shouldReturnEmpty_whenNotFound() throws Exception {
        when(transport.execute(any()))
                .thenReturn(response(HttpStatus.NOT_FOUND.code(), "{\"message\":\"404 Not found\"}"));
        final JsonCodec codec = mock(JsonCodec.class);

        final Optional<TestUser> user;
        try (final GitLabClient client = TestGitLabClients.raw(
                transport, TestClients.configurationBuilder(GITLAB_BASE).build(), TestClients.auth())) {
            final GitLabCaller spied = new GitLabCaller(client, codec);
            user = spied.find(new TestApi(spied).get(USERS_MISSING), TestUser.class);
        }

        assertThat(user).isEmpty();
        verify(codec, never()).decode(any(byte[].class), eq(JsonNode.class));
    }

    @Test
    void find_shouldThrow_whenForbidden() throws Exception {
        when(transport.execute(any())).thenReturn(response(HttpStatus.FORBIDDEN.code(), "{\"message\":\"nope\"}"));

        final Throwable thrown = catchThrowable(() -> caller.find(api.get(USERS_MISSING), TestUser.class));

        assertThat(thrown).isInstanceOf(GitLabForbiddenException.class);
    }

    @Test
    void fetchExcept_shouldReturnEmpty_whenStatusMatches() throws Exception {
        when(transport.execute(any())).thenReturn(response(HttpStatus.NO_CONTENT.code(), null));

        final Optional<TestUser> user = caller.fetchExcept(api.get(MERGES), TestUser.class, HttpStatus.NO_CONTENT);

        assertThat(user).isEmpty();
    }

    @Test
    void fetchExcept_shouldReturnEmpty_whenStatusMatchesRegardlessOfBody() throws Exception {
        when(transport.execute(any())).thenReturn(response(HttpStatus.NO_CONTENT.code(), "{\"a\":1}"));

        final Optional<TestUser> user = caller.fetchExcept(api.get(MERGES), TestUser.class, HttpStatus.NO_CONTENT);

        assertThat(user).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", " { \n\t} ", "{\r\n}", "{\f}", "{ }"})
    void fetchExcept_shouldReturnEmpty_whenBodyIsEmptyJsonObject(final String body) throws Exception {
        when(transport.execute(any())).thenReturn(ok(body));

        final Optional<TestUser> user = caller.fetchExcept(api.get(SETTINGS), TestUser.class, HttpStatus.NO_CONTENT);

        assertThat(user).isEmpty();
    }

    @Test
    void fetchExcept_shouldReturnEmpty_whenTypeReferenceBodyIsEmptyJsonObject() throws Exception {
        when(transport.execute(any())).thenReturn(ok("{}"));

        final Optional<List<TestUser>> users =
                caller.fetchExcept(api.get(SETTINGS), JsonTypes.listOf(TestUser.class), HttpStatus.NO_CONTENT);

        assertThat(users).isEmpty();
    }

    @Test
    void fetchExcept_shouldDecodeClass_whenBodyPresentAndStatusNotListed() throws Exception {
        when(transport.execute(any())).thenReturn(ok(ALICE));

        final Optional<TestUser> user = caller.fetchExcept(api.get(USERS_ALICE), TestUser.class, HttpStatus.NO_CONTENT);

        assertThat(user).contains(TestUser.ALICE);
    }

    @Test
    void fetchExcept_shouldDecodeTypeReference_whenBodyPresent() throws Exception {
        when(transport.execute(any())).thenReturn(ok("[" + ALICE + "]"));

        final Optional<List<TestUser>> users = caller.fetchExcept(
                api.get(USERS), JsonTypes.listOf(TestUser.class), HttpStatus.ACCEPTED, HttpStatus.NO_CONTENT);

        assertThat(users).contains(List.of(TestUser.ALICE));
    }

    @Test
    void fetchExcept_shouldReturnEmpty_whenBodyAbsentAndStatusNotListed() throws Exception {
        when(transport.execute(any())).thenReturn(okResponse());

        final Optional<TestUser> user = caller.fetchExcept(api.get(USERS_ALICE), TestUser.class, HttpStatus.NO_CONTENT);

        assertThat(user).isEmpty();
    }

    @Test
    void fetchExcept_shouldThrow_whenStatusesNull() {
        final Throwable thrown =
                catchThrowable(() -> caller.fetchExcept(api.get(USERS_ALICE), TestUser.class, (HttpStatus[]) null));

        assertThat(thrown).isInstanceOf(NullPointerException.class);
    }

    @Test
    void fetchExcept_shouldThrow_whenTypeNull() {
        final Throwable thrown = catchThrowable(
                () -> caller.fetchExcept(api.get(USERS_ALICE), (Class<TestUser>) null, HttpStatus.NO_CONTENT));

        assertThat(thrown).isInstanceOf(NullPointerException.class);
    }

    @Test
    void exists_shouldReturnFalse_whenNotFound() throws Exception {
        when(transport.execute(any()))
                .thenReturn(response(HttpStatus.NOT_FOUND.code(), "{\"message\":\"404 Not found\"}"));
        final JsonCodec codec = mock(JsonCodec.class);

        final boolean exists;
        try (final GitLabClient client = TestGitLabClients.raw(
                transport, TestClients.configurationBuilder(GITLAB_BASE).build(), TestClients.auth())) {
            final GitLabCaller spied = new GitLabCaller(client, codec);
            exists = spied.exists(new TestApi(spied).get(MEMBER));
        }

        assertThat(exists).isFalse();
        verify(codec, never()).decode(any(byte[].class), eq(JsonNode.class));
    }

    @Test
    void exists_shouldReturnTrue_whenNoContent() throws Exception {
        when(transport.execute(any())).thenReturn(response(HttpStatus.NO_CONTENT.code(), null));

        assertThat(caller.exists(api.get(MEMBER))).isTrue();
    }

    @Test
    void exists_shouldNotFollowRedirects_whenFound() throws Exception {
        when(transport.execute(any()))
                .thenReturn(HttpResponses.of(
                        HttpStatus.FOUND.code(),
                        Map.of(LOCATION, List.of("https://gitlab.com/api/v4/elsewhere")),
                        HttpBody.absent()));

        final Throwable thrown = catchThrowable(() -> caller.exists(api.get(MOVED)));

        verify(transport, times(1)).execute(any());
        assertThat(thrown).isInstanceOf(GitLabApiException.class);
    }

    @Test
    void exists_shouldLeaveRedirectFollowingOn_whenCallIsReused() throws Exception {
        when(transport.execute(any()))
                .thenReturn(response(HttpStatus.NO_CONTENT.code(), null))
                .thenReturn(HttpResponses.of(
                        HttpStatus.FOUND.code(),
                        Map.of(LOCATION, List.of("https://gitlab.com/api/v4/elsewhere")),
                        HttpBody.absent()))
                .thenReturn(response(HttpStatus.OK.code(), "{\"ok\":true}"));

        final HttpCall call = api.get(MOVED);
        caller.exists(call);
        final JsonNode node = caller.fetch(call, JsonNode.class);

        verify(transport, times(3)).execute(any());
        assertThat(node.get("ok").asBoolean()).isTrue();
    }

    @Test
    void exists_shouldThrow_whenServerError() throws Exception {
        when(transport.execute(any())).thenReturn(response(HttpStatus.INTERNAL_SERVER_ERROR.code(), "oops"));

        final Throwable thrown = catchThrowable(() -> caller.exists(api.get(MEMBER)));

        assertThat(thrown).isInstanceOf(GitLabApiException.class);
    }

    @Test
    void list_shouldThrow_whenKindNotAllowed() {
        final Throwable thrown = catchThrowable(() -> caller.list(
                api.get(USERS),
                GitLabKeysetRequest.of("id", "asc"),
                GitLabListSpec.pages(JsonTypes.listOf(Object.class))));

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("KEYSET");
    }

    @Test
    void list_shouldThrow_whenCallIsNotGet() {
        final Throwable thrown = catchThrowable(() -> caller.list(
                api.post(USERS), GitLabPageRequest.byPage(), GitLabListSpec.pages(JsonTypes.listOf(Object.class))));

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("GET");
    }

    @Test
    void list_shouldThrow_whenCallHasBody() {
        final HttpCall call = api.get(USERS).withBody(HttpBody.of(new byte[] {1}));

        final Throwable thrown = catchThrowable(() ->
                caller.list(call, GitLabPageRequest.byPage(), GitLabListSpec.pages(JsonTypes.listOf(Object.class))));

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("body");
    }

    @Test
    void list_shouldThrow_whenSpecNull() {
        final Throwable thrown = catchThrowable(() -> caller.list(api.get(USERS), GitLabPageRequest.byPage(), null));

        assertThat(thrown).isInstanceOf(NullPointerException.class);
    }

    @Test
    void query_shouldThrow_whenMapNull() {
        final Throwable thrown = catchThrowable(() -> api.get(USERS).withQuery(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class);
    }

    @Test
    void json_shouldThrow_whenBodyNull() {
        final Throwable thrown = catchThrowable(() -> caller.json(api.post(USERS), null));

        assertThat(thrown).isInstanceOf(NullPointerException.class);
    }

    @Test
    void send_shouldThrow_whenCallNull() {
        final Throwable thrown = catchThrowable(() -> caller.send(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class);
    }

    @Test
    void send_shouldThrowForbidden_whenStatusIsForbidden() throws Exception {
        when(transport.execute(any())).thenReturn(response(HttpStatus.FORBIDDEN.code(), "{\"message\":\"nope\"}"));

        final Throwable thrown = catchThrowable(() -> caller.send(api.get(USER)));

        assertThat(thrown).isInstanceOf(GitLabForbiddenException.class);
    }
}
