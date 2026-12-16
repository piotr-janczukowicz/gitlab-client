package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.gitlab.client.GitLabClientSupport.delete;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabClientSupport.get;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabClientSupport.getUri;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabClientSupport.getWithoutFollowingRedirects;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabClientSupport.location;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabClientSupport.patch;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabClientSupport.post;
import static io.github.piotr_janczukowicz.gitlab.client.GitLabClientSupport.put;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.ACCEPT;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.AUTHORIZATION;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.LOCATION;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.USER_AGENT;
import static io.github.piotr_janczukowicz.test.TestClients.GITLAB_BASE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.piotr_janczukowicz.gitlab.client.GitLabCaller;
import io.github.piotr_janczukowicz.gitlab.client.GitLabClient;
import io.github.piotr_janczukowicz.gitlab.client.GitLabClientConfiguration;
import io.github.piotr_janczukowicz.gitlab.client.TestGitLabClients;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabApiException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabForbiddenException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabUnauthorizedException;
import io.github.piotr_janczukowicz.http.HttpBody;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.HttpMethod;
import io.github.piotr_janczukowicz.http.HttpRequest;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.HttpStatus;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import io.github.piotr_janczukowicz.pagination.PaginationConfiguration;
import io.github.piotr_janczukowicz.test.TestClients;
import io.github.piotr_janczukowicz.test.http.HttpTransportMocks;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import io.github.piotr_janczukowicz.uri.PathTemplate;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

@UnitTest
class GitLabClientTest {

    private static final String ARCHIVE_PATH = "/projects/1/repository/archive";
    private static final String API = "https://gitlab.com/api/v4";
    private HttpTransport transport;

    @BeforeEach
    void setUpTransport() {
        transport = HttpTransportMocks.mock();
    }

    @ParameterizedTest
    @MethodSource("io.github.piotr_janczukowicz.test.TestHosts#apiBases")
    void get_shouldSendHeaders_whenQueryEmpty(final URI base) throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client =
                TestGitLabClients.raw(transport, TestClients.configuration(base), TestClients.auth())) {
            get(client, "/user");
        }

        final HttpRequest request = captureSingleRequest();

        assertSoftly(softly -> {
            softly.assertThat(request.method()).isEqualTo(HttpMethod.GET);
            softly.assertThat(request.uri()).isEqualTo(base.resolve("api/v4/user"));
            softly.assertThat(request.headers().get(AUTHORIZATION)).contains("Bearer gl-token");
            softly.assertThat(request.headers().get(USER_AGENT)).contains(TestClients.USER_AGENT);
        });
    }

    @Test
    void get_shouldApplyExtraHeaders_whenHttpHeadersProvided() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());
        final GitLabClientConfiguration config = TestClients.configurationBuilder(GITLAB_BASE)
                .settings(s -> s.defaultHeaders(HttpHeaders.of("X-Custom", "from-headers")))
                .build();

        try (final GitLabClient client = TestGitLabClients.raw(transport, config, TestClients.auth())) {
            get(client, "/user");
        }

        assertThat(captureSingleRequest().headers().get("X-Custom")).contains("from-headers");
    }

    @Test
    void get_shouldApplyOverlayHeaders_whenOverlayProvided() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            get(client, "/user", Map.of(), HttpHeaders.of("Sudo", "alice"));
        }

        assertThat(captureSingleRequest().headers().get("Sudo")).contains("alice");
    }

    @Test
    void execute_shouldReturnResponse_whenStatusIsExpected() throws IOException {
        when(transport.execute(any()))
                .thenReturn(new HttpResponse(
                        HttpStatus.NOT_FOUND.code(), HttpHeaders.empty(), HttpBody.of(new byte[] {1})));

        final HttpResponse response;
        try (final GitLabClient client = newClient()) {
            response = client.execute(HttpCall.get("/missing"), Set.of(HttpStatus.NOT_FOUND.code()));
        }

        assertThat(response.statusCode()).isEqualTo(HttpStatus.NOT_FOUND.code());
    }

    @Test
    void execute_shouldThrow_whenStatusIsNotExpected() throws IOException {
        when(transport.execute(any()))
                .thenReturn(new HttpResponse(
                        HttpStatus.FORBIDDEN.code(),
                        HttpHeaders.empty(),
                        HttpBody.of("{\"message\":\"no\"}".getBytes(StandardCharsets.UTF_8))));

        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            thrown = catchThrowable(() -> client.execute(HttpCall.get("/secret"), Set.of(HttpStatus.NOT_FOUND.code())));
        }

        assertThat(thrown).isInstanceOf(GitLabForbiddenException.class);
    }

    @Test
    void execute_shouldThrow_whenExpectedStatusesNull() throws IOException {
        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            thrown = catchThrowable(() -> client.execute(HttpCall.get("/user"), null));
        }

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("expectedStatuses");
        verify(transport, never()).execute(any());
    }

    @Test
    void post_shouldSendBody_whenBodyProvided() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            post(client, "/projects", HttpBody.of(new byte[] {1, 2}));
        }

        final HttpRequest request = captureSingleRequest();
        assertSoftly(softly -> {
            softly.assertThat(request.method()).isEqualTo(HttpMethod.POST);
            softly.assertThat(request.body().mapBytes(bytes -> bytes, () -> new byte[0]))
                    .containsExactly(1, 2);
        });
    }

    @Test
    void get_shouldAppendQuery_whenQueryProvided() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            get(client, "/projects", Map.of("search", "demo"));
        }

        assertThat(captureSingleRequest().uri()).hasToString(API + "/projects?search=demo");
    }

    @Test
    void post_shouldAppendQuery_whenQueryProvided() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            post(client, "/projects", Map.of("a", "b"), HttpBody.of(new byte[] {1}));
        }

        assertThat(captureSingleRequest().uri()).hasToString(API + "/projects?a=b");
    }

    @Test
    void put_shouldSendBodyAndQuery_whenProvided() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            put(client, "/projects/1", Map.of("a", "b"), HttpBody.of(new byte[] {7}));
        }

        final HttpRequest request = captureSingleRequest();
        assertSoftly(softly -> {
            softly.assertThat(request.method()).isEqualTo(HttpMethod.PUT);
            softly.assertThat(request.uri()).hasToString(API + "/projects/1?a=b");
            softly.assertThat(request.body().mapBytes(bytes -> bytes, () -> new byte[0]))
                    .containsExactly(7);
        });
    }

    @Test
    void patch_shouldSendBodyAndQuery_whenProvided() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            patch(client, "/projects/1", Map.of("a", "b"), HttpBody.of(new byte[] {8}));
        }

        final HttpRequest request = captureSingleRequest();
        assertSoftly(softly -> {
            softly.assertThat(request.method()).isEqualTo(HttpMethod.PATCH);
            softly.assertThat(request.uri()).hasToString(API + "/projects/1?a=b");
        });
    }

    @Test
    void delete_shouldSendDeleteWithQuery_whenCalled() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            delete(client, "/projects/1", Map.of("force", "true"));
        }

        final HttpRequest request = captureSingleRequest();
        assertSoftly(softly -> {
            softly.assertThat(request.method()).isEqualTo(HttpMethod.DELETE);
            softly.assertThat(request.uri()).hasToString(API + "/projects/1?force=true");
        });
    }

    @Test
    void delete_shouldSendBody_whenBodyProvided() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());
        final HttpBody body = HttpBody.of(new byte[] {9});

        try (final GitLabClient client = newClient()) {
            delete(client, "/projects/1", Map.of(), body);
        }

        assertThat(captureSingleRequest().body()).isEqualTo(body);
    }

    @Test
    void getUri_shouldSendAbsoluteUri_whenCalled() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            getUri(client, URI.create(API + "/user?page=2"), HttpHeaders.empty());
        }

        assertThat(captureSingleRequest().uri()).hasToString(API + "/user?page=2");
    }

    @Test
    void getUri_shouldThrow_whenOriginDiffers() {
        final URI evil = URI.create("https://evil.example/api/v4/user");

        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            final HttpCall call = HttpCall.get(evil);

            thrown = catchThrowable(() -> client.execute(call));
        }

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("API base URI");
    }

    @Test
    void get_shouldPercentEncodeQuery_whenValueContainsReservedCharacters() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            get(client, "/search", Map.of("search", "group/demo is:open"));
        }

        assertThat(captureSingleRequest().uri()).hasToString(API + "/search?search=group%2Fdemo%20is%3Aopen");
    }

    @Test
    void get_shouldPercentEncodeQuery_whenValueContainsPlusOrUnicode() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            get(client, "/search", Map.of("search", "a+b café"));
        }

        assertThat(captureSingleRequest().uri()).hasToString(API + "/search?search=a%2Bb%20caf%C3%A9");
    }

    @Test
    void get_shouldRepeatBracketQuery_whenMultipleValues() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            client.execute(HttpCall.get("/issues").withQueryValues(Map.of("labels[]", List.of("bug", "help"))));
        }

        final HttpRequest request = captureSingleRequest();
        assertSoftly(softly -> {
            softly.assertThat(request.uri()).hasParameter("labels[]", "bug");
            softly.assertThat(request.uri()).hasParameter("labels[]", "help");
        });
    }

    @Test
    void get_shouldPercentEncodePath_whenSegmentHasReservedCharacters() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            get(client, PathTemplate.of("/projects/{id}/files/{path}").expand("g/p", "%#? file"));
        }

        assertThat(captureSingleRequest().uri()).hasToString(API + "/projects/g%2Fp/files/%25%23%3F%20file");
    }

    @Test
    void get_shouldPassThroughPerPage_whenQueryContainsPerPage() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            get(client, "/projects", Map.of("per_page", "50"));
        }

        assertThat(captureSingleRequest().uri()).hasToString(API + "/projects?per_page=50");
    }

    @Test
    void get_shouldOverrideDefaultHeaders_whenExtraHeadersProvided() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());
        final GitLabClientConfiguration config = TestClients.configurationBuilder(GITLAB_BASE)
                .settings(s -> s.defaultHeaders(HttpHeaders.of(Map.of(ACCEPT, "text/plain", "X-Custom", "value"))))
                .build();

        try (final GitLabClient client = TestGitLabClients.raw(transport, config, TestClients.auth())) {
            get(client, "/user");
        }

        final HttpRequest request = captureSingleRequest();
        assertSoftly(softly -> {
            softly.assertThat(request.headers().get(ACCEPT)).contains("text/plain");
            softly.assertThat(request.headers().get("X-Custom")).contains("value");
        });
    }

    @Test
    void get_shouldResolvePathWithoutLeadingSlash_whenPathRelative() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            get(client, "user");
        }

        assertThat(captureSingleRequest().uri()).hasToString(API + "/user");
    }

    @Test
    void execute_shouldFollowCrossOrigin_whenHeadRedirects() throws IOException {
        when(transport.execute(any()))
                .thenReturn(redirect(HttpStatus.FOUND, "https://example.test/user"), okResponse());

        try (final GitLabClient client = newClient()) {
            client.execute(HttpCall.of(HttpMethod.HEAD, "/start"));
        }

        final ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(transport, times(2)).execute(captor.capture());
        assertSoftly(softly -> {
            softly.assertThat(captor.getAllValues().get(1).headers().get(AUTHORIZATION))
                    .isEmpty();
            softly.assertThat(captor.getAllValues().get(1).method()).isEqualTo(HttpMethod.HEAD);
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {301, 302, 303})
    void execute_shouldKeepHead_whenHeadIsRedirected(final int status) throws IOException {
        when(transport.execute(any()))
                .thenReturn(new HttpResponse(status, locationHeader(API + "/user"), HttpBody.absent()), okResponse());

        try (final GitLabClient client = newClient()) {
            client.execute(HttpCall.of(HttpMethod.HEAD, "/start"));
        }

        final ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(transport, times(2)).execute(captor.capture());
        assertThat(captor.getAllValues().get(1).method()).isEqualTo(HttpMethod.HEAD);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://localhost:8080/",
                "http://app.localhost/",
                "http://127.0.0.1:8080/",
                "http://[::1]:8080/",
                "https://gitlab.com/"
            })
    void builder_shouldBuild_whenBaseUriSchemeAndHostVary(final String baseUri) {
        final GitLabClientConfiguration config = TestClients.configuration(URI.create(baseUri));

        try (final GitLabClient client = TestGitLabClients.raw(transport, config, TestClients.auth())) {
            assertThat(client).isNotNull();
        }
    }

    @Test
    void build_shouldThrow_whenBaseUriIsPlainHttpOnANonLoopbackHost() {
        final DefaultGitLabClient.Builder builder = DefaultGitLabClient.builder(
                        transport,
                        TestClients.configuration(URI.create("http://gitlab.example.test/")),
                        TestClients.auth())
                .userAgent(TestClients.USER_AGENT);

        final Throwable thrown = catchThrowable(builder::build);

        assertThat(thrown)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("http://gitlab.example.test/")
                .hasMessageContaining("allowInsecureHttp(true)");
    }

    @Test
    void build_shouldBuild_whenPlainHttpIsAllowedExplicitly() {
        final GitLabClientConfiguration config = TestClients.configurationBuilder(
                        URI.create("http://gitlab.example.test/"))
                .settings(s -> s.allowInsecureHttp(true))
                .build();

        try (final GitLabClient client = DefaultGitLabClient.builder(transport, config, TestClients.auth())
                .userAgent(TestClients.USER_AGENT)
                .build()) {
            assertThat(client).isNotNull();
        }
    }

    @Test
    void build_shouldCloseTransport_whenPlainHttpIsRefused() {
        final DefaultGitLabClient.Builder builder = DefaultGitLabClient.builder(
                        transport,
                        TestClients.configuration(URI.create("http://gitlab.example.test/")),
                        TestClients.auth())
                .userAgent(TestClients.USER_AGENT);

        final Throwable thrown = catchThrowable(builder::build);

        assertThat(thrown).isInstanceOf(IllegalStateException.class);
        verify(transport, times(1)).close();
    }

    @Test
    void build_shouldThrow_whenUserAgentNotSet() {
        final DefaultGitLabClient.Builder builder =
                DefaultGitLabClient.builder(transport, configuration(), TestClients.auth());

        final Throwable thrown = catchThrowable(builder::build);

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("userAgent");
    }

    @ParameterizedTest
    @ValueSource(strings = {"bad\nagent", "bad\ragent", "tab\tagent", "café/1.0", "\u0001"})
    void userAgent_shouldThrow_whenValueHasCharactersOtherThanVisibleAscii(final String value) {
        final DefaultGitLabClient.Builder builder =
                DefaultGitLabClient.builder(transport, configuration(), TestClients.auth());

        final Throwable thrown = catchThrowable(() -> builder.userAgent(value));

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("visible ASCII");
    }

    @Test
    void userAgent_shouldThrow_whenBlankOrNull() {
        final DefaultGitLabClient.Builder builder =
                DefaultGitLabClient.builder(transport, configuration(), TestClients.auth());

        assertSoftly(softly -> {
            softly.assertThat(catchThrowable(() -> builder.userAgent(" ")))
                    .isInstanceOf(IllegalArgumentException.class);
            softly.assertThat(catchThrowable(() -> builder.userAgent(null))).isInstanceOf(NullPointerException.class);
        });
    }

    @Test
    void get_shouldSendConfiguredUserAgent_whenUserAgentSet() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = DefaultGitLabClient.builder(transport, configuration(), TestClients.auth())
                .userAgent("my-app/2.3")
                .build()) {
            get(client, "/user");
        }

        assertThat(captureSingleRequest().headers().get(USER_AGENT)).contains("my-app/2.3");
    }

    @Test
    void builder_shouldThrow_whenAuthNull() {
        final Throwable thrown = catchThrowable(() ->
                DefaultGitLabClient.builder(transport, configuration(), null).userAgent(TestClients.USER_AGENT));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("auth");
    }

    @Test
    void builder_shouldThrow_whenConfigurationNull() {
        final Throwable thrown = catchThrowable(() ->
                DefaultGitLabClient.builder(transport, null, TestClients.auth()).userAgent(TestClients.USER_AGENT));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("configuration");
    }

    @Test
    void builder_shouldThrow_whenTransportNull() {
        final Throwable thrown =
                catchThrowable(() -> DefaultGitLabClient.builder(null, configuration(), TestClients.auth())
                        .userAgent(TestClients.USER_AGENT));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("transport");
    }

    @Test
    void pagination_shouldReturnBuilderPagination_whenSet() {
        final PaginationConfiguration pagination =
                PaginationConfiguration.builder().maxPages(2).perPage(30).build();
        final GitLabClientConfiguration config = TestClients.configurationBuilder(GITLAB_BASE)
                .settings(s -> s.pagination(pagination))
                .build();

        final GitLabClient client = DefaultGitLabClient.builder(transport, config, TestClients.auth())
                .userAgent(TestClients.USER_AGENT)
                .build();

        assertThat(client.pagination()).isSameAs(pagination);
    }

    @Test
    void pagination_shouldReturnDefaults_whenBuilderDoesNotSetPagination() {
        final PaginationConfiguration pagination;
        try (final GitLabClient client = newClient()) {
            pagination = client.pagination();
        }

        assertThat(pagination).isEqualTo(PaginationConfiguration.defaults());
    }

    @Test
    void close_shouldCloseTransportOnce_whenRootClientClosed() {
        final GitLabClient client = newClient();
        try (client) {
            verify(transport, never()).close();
        }

        verify(transport, times(1)).close();
    }

    @Test
    void execute_shouldSendCurrentToken_whenTokenUnchangedThenRotate() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());
        final Iterator<String> tokens = List.of("t1", "t1", "t2").iterator();
        try (final GitLabClient client =
                TestGitLabClients.raw(transport, configuration(), AuthenticationProviders.bearer(tokens::next))) {
            get(client, "/user");
            get(client, "/user");
            get(client, "/user");
        }

        final ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(transport, times(3)).execute(captor.capture());
        final List<HttpHeaders> headers =
                captor.getAllValues().stream().map(HttpRequest::headers).toList();

        assertSoftly(softly -> {
            softly.assertThat(headers.getFirst().get(AUTHORIZATION)).contains("Bearer t1");
            softly.assertThat(headers.get(1).get(AUTHORIZATION)).contains("Bearer t1");
            softly.assertThat(headers.get(2).get(AUTHORIZATION)).contains("Bearer t2");
        });
    }

    @Test
    void execute_shouldSendNoAuthorization_whenNone() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client =
                TestGitLabClients.raw(transport, configuration(), AuthenticationProviders.none())) {
            get(client, "/user");
        }

        final HttpRequest request = captureSingleRequest();
        assertSoftly(softly -> {
            softly.assertThat(request.headers().get(AUTHORIZATION)).isEmpty();
            softly.assertThat(request.credentialId()).isNull();
            softly.assertThat(request.credentialKey()).isEqualTo("anonymous");
        });
    }

    @Test
    void execute_shouldNotResend_whenUnauthenticatedRequestRejected() throws IOException {
        when(transport.execute(any()))
                .thenReturn(new HttpResponse(HttpStatus.UNAUTHORIZED.code(), HttpHeaders.empty(), HttpBody.absent()));

        final Throwable thrown;
        try (final GitLabClient client =
                TestGitLabClients.raw(transport, configuration(), AuthenticationProviders.none())) {
            final HttpCall call = HttpCall.get("/user");
            thrown = catchThrowable(() -> client.execute(call));
        }

        assertThat(thrown).isInstanceOf(GitLabUnauthorizedException.class);
        verify(transport, times(1)).execute(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://evil.example/users", "//evil.example/users"})
    void execute_shouldThrowAndSkipTransport_whenPathNotRelative(final String path) throws IOException {
        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            final HttpCall call = HttpCall.get(path);
            thrown = catchThrowable(() -> client.execute(call));
        }

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
        verify(transport, never()).execute(any());
    }

    @Test
    void execute_shouldThrowAndSkipTransport_whenDotSegmentsEscapeBase() throws IOException {
        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            final HttpCall call = HttpCall.get("foo/../../../admin");
            thrown = catchThrowable(() -> client.execute(call));
        }

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
        verify(transport, never()).execute(any());
    }

    @Test
    void execute_shouldThrowAndSkipTransport_whenAbsoluteUriOffOrigin() throws IOException {
        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            final HttpCall call = HttpCall.get(URI.create("https://evil.example/users"));
            thrown = catchThrowable(() -> client.execute(call));
        }

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
        verify(transport, never()).execute(any());
    }

    @Test
    void execute_shouldAppendQuery_whenAbsoluteUriHasQuery() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        try (final GitLabClient client = newClient()) {
            getUri(client, URI.create(API + "/users"), Map.of("since", "1"), HttpHeaders.empty());
        }

        assertThat(captureSingleRequest().uri()).hasToString(API + "/users?since=1");
    }

    @Test
    void execute_shouldThrow_whenUriIsRelative() {
        final Throwable thrown = catchThrowable(() -> HttpCall.get(URI.create("/users")));

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("absolute");
    }

    @Test
    void location_shouldReturnLocation_whenResponseIsFound() throws IOException {
        when(transport.execute(any())).thenReturn(redirect(HttpStatus.FOUND, "https://storage.example.test/a.tar.gz"));

        final URI location;
        try (final GitLabClient client = newClient()) {
            location = location(client, ARCHIVE_PATH, HttpHeaders.empty());
        }

        assertThat(location).hasToString("https://storage.example.test/a.tar.gz");
    }

    @Test
    void location_shouldSendSingleApiRequest_whenCalled() throws IOException {
        when(transport.execute(any())).thenReturn(redirect(HttpStatus.FOUND, "https://storage.example.test/a.tar.gz"));

        try (final GitLabClient client = newClient()) {
            location(client, ARCHIVE_PATH, HttpHeaders.empty());
        }

        assertThat(captureSingleRequest().uri()).hasToString(API + ARCHIVE_PATH);
    }

    @Test
    void location_shouldThrow_whenStatusNotFound() throws IOException {
        when(transport.execute(any()))
                .thenReturn(new HttpResponse(HttpStatus.NOT_FOUND.code(), HttpHeaders.empty(), HttpBody.absent()));

        final Throwable thrown = locationFailure();

        assertThat(thrown).isInstanceOf(GitLabApiException.class);
    }

    @Test
    void location_shouldReturnLocation_whenStatusIsTemporaryRedirect() throws IOException {
        when(transport.execute(any()))
                .thenReturn(new HttpResponse(
                        HttpStatus.TEMPORARY_REDIRECT.code(), locationHeader("/other"), HttpBody.absent()));

        final URI location;
        try (final GitLabClient client = newClient()) {
            location = location(client, ARCHIVE_PATH, HttpHeaders.empty());
        }

        assertThat(location).hasToString("https://gitlab.com/other");
        verify(transport).execute(any());
    }

    @Test
    void location_shouldThrow_whenLocationMissing() throws IOException {
        when(transport.execute(any()))
                .thenReturn(new HttpResponse(HttpStatus.FOUND.code(), HttpHeaders.empty(), HttpBody.absent()));

        final Throwable thrown = locationFailure();

        assertThat(thrown).isInstanceOf(GitLabApiException.class).hasMessageContaining(LOCATION);
    }

    @Test
    void location_shouldThrow_whenLocationSchemeIsNotHttp() throws IOException {
        when(transport.execute(any())).thenReturn(redirect(HttpStatus.FOUND, "ftp://example.com/x"));

        final Throwable thrown = locationFailure();

        assertThat(thrown).isInstanceOf(GitLabApiException.class).hasMessage("redirect to unsupported scheme");
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 204})
    void location_shouldThrowIllegalState_whenResponseIsSuccessful(final int status) throws IOException {
        when(transport.execute(any())).thenReturn(new HttpResponse(status, HttpHeaders.empty(), HttpBody.absent()));

        final Throwable thrown = locationFailure();

        assertThat(thrown).isInstanceOf(IllegalStateException.class).hasMessageContaining("expected a redirect");
    }

    @Test
    void location_shouldThrowForbidden_whenStatusIsForbidden() throws IOException {
        when(transport.execute(any()))
                .thenReturn(redirect(HttpStatus.FORBIDDEN, "https://storage.example.test/x?token=secret"));

        final Throwable thrown = locationFailure();

        assertThat(thrown)
                .isInstanceOf(GitLabForbiddenException.class)
                .satisfies(
                        error -> assertThat(String.valueOf(error.getMessage())).doesNotContain("token=secret"));
    }

    @Test
    void location_shouldThrow_whenLocationBlank() throws IOException {
        when(transport.execute(any())).thenReturn(redirect(HttpStatus.FOUND, " "));

        final Throwable thrown = locationFailure();

        assertThat(thrown).isInstanceOf(GitLabApiException.class);
    }

    @Test
    void post_shouldNotFollow_whenFoundRedirectWouldDowngradeToGet() throws IOException {
        when(transport.execute(any())).thenReturn(redirect(HttpStatus.FOUND, "https://example.test/user"));

        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            final HttpCall call = HttpCall.of(HttpMethod.POST, "/user").withBody(HttpBody.of(new byte[] {1}));
            thrown = catchThrowable(() -> client.execute(call));
        }

        assertThat(thrown).isInstanceOf(GitLabApiException.class).hasMessageContaining("would be sent as GET");
        assertRedirectMetadata(thrown, HttpStatus.FOUND, HttpMethod.POST, API + "/user");
        verify(transport, times(1)).execute(any());
    }

    @Test
    void post_shouldNotFollow_whenTemporaryRedirectIsCrossOrigin() throws IOException {
        when(transport.execute(any())).thenReturn(redirect(HttpStatus.TEMPORARY_REDIRECT, "https://example.test/user"));

        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            final HttpCall call = HttpCall.of(HttpMethod.POST, "/user").withBody(HttpBody.of(new byte[] {1}));
            thrown = catchThrowable(() -> client.execute(call));
        }

        assertThat(thrown)
                .isInstanceOf(GitLabApiException.class)
                .hasMessage("cross-origin redirect not followed for POST");
        verify(transport, times(1)).execute(any());
    }

    @Test
    void get_shouldSendOnlySafeHeaders_whenRedirectIsCrossOrigin() throws IOException {
        when(transport.execute(any()))
                .thenReturn(redirect(HttpStatus.FOUND, "https://example.test/user"), okResponse());
        final GitLabClientConfiguration config = TestClients.configurationBuilder(GITLAB_BASE)
                .settings(s -> s.defaultHeaders(HttpHeaders.of(Map.of("X-Custom", "secret"))))
                .build();

        try (final GitLabClient client = TestGitLabClients.raw(transport, config, TestClients.auth())) {
            get(client, "/user");
        }

        final ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(transport, times(2)).execute(captor.capture());
        assertSoftly(softly -> {
            softly.assertThat(captor.getAllValues().getFirst().headers().get("X-Custom"))
                    .contains("secret");
            softly.assertThat(captor.getAllValues().get(1).headers().get("X-Custom"))
                    .isEmpty();
            softly.assertThat(captor.getAllValues().get(1).headers().get(AUTHORIZATION))
                    .isEmpty();
        });
    }

    @Test
    void get_shouldKeepAuthorizationDropped_whenRedirectReturnsToOrigin() throws IOException {
        when(transport.execute(any()))
                .thenReturn(
                        redirect(HttpStatus.FOUND, "https://example.test/mid"),
                        redirect(HttpStatus.FOUND, API + "/user"),
                        okResponse());

        try (final GitLabClient client = newClient()) {
            get(client, "/start");
        }

        final ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(transport, times(3)).execute(captor.capture());
        assertThat(captor.getAllValues().get(2).headers().get(AUTHORIZATION)).isEmpty();
    }

    @Test
    void get_shouldNotFollow_whenHttpsRedirectsToHttp() throws IOException {
        when(transport.execute(any())).thenReturn(redirect(HttpStatus.FOUND, "http://gitlab.com/api/v4/user"));

        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            final HttpCall call = HttpCall.get("/user");
            thrown = catchThrowable(() -> client.execute(call));
        }

        assertThat(thrown).isInstanceOf(GitLabApiException.class).hasMessage("https to http redirect is not followed");
        verify(transport, times(1)).execute(any());
    }

    @Test
    void get_shouldFollowAsGet_whenSeeOther() throws IOException {
        when(transport.execute(any())).thenReturn(redirect(HttpStatus.SEE_OTHER, API + "/user"), okResponse());

        try (final GitLabClient client = newClient()) {
            get(client, "/users/me");
        }

        final ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(transport, times(2)).execute(captor.capture());
        assertThat(captor.getAllValues().get(1).method()).isEqualTo(HttpMethod.GET);
    }

    @Test
    void post_shouldRepeatBody_whenTemporaryRedirect() throws IOException {
        when(transport.execute(any()))
                .thenReturn(
                        redirect(HttpStatus.TEMPORARY_REDIRECT, API + "/projects"),
                        new HttpResponse(HttpStatus.CREATED.code(), HttpHeaders.empty(), HttpBody.absent()));

        try (final GitLabClient client = newClient()) {
            post(client, "/projects", HttpBody.of(new byte[] {3}));
        }

        final ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(transport, times(2)).execute(captor.capture());
        assertSoftly(softly -> {
            softly.assertThat(captor.getAllValues().get(1).method()).isEqualTo(HttpMethod.POST);
            softly.assertThat(captor.getAllValues().get(1).body().mapBytes(bytes -> bytes, () -> new byte[0]))
                    .containsExactly(3);
        });
    }

    @Test
    void get_shouldThrow_whenRedirectHopLimitExceeded() throws IOException {
        when(transport.execute(any())).thenReturn(redirect(HttpStatus.FOUND, API + "/next"));

        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            final HttpCall call = HttpCall.get("/start");
            thrown = catchThrowable(() -> client.execute(call));
        }

        assertThat(thrown).isInstanceOf(GitLabApiException.class).hasMessageContaining("hop limit");
        verify(transport, times(6)).execute(any());
    }

    @Test
    void get_shouldThrow_whenRedirectLocationMissing() throws IOException {
        when(transport.execute(any()))
                .thenReturn(new HttpResponse(HttpStatus.FOUND.code(), HttpHeaders.empty(), HttpBody.absent()));

        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            final HttpCall call = HttpCall.get("/user");
            thrown = catchThrowable(() -> client.execute(call));
        }

        assertThat(thrown).isInstanceOf(GitLabApiException.class).hasMessageContaining("missing Location");
        assertRedirectMetadata(thrown, HttpStatus.FOUND, HttpMethod.GET, API + "/user");
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://", "//x:99999", "https://gitlab.com:99999/x"})
    void get_shouldThrow_whenRedirectLocationIsMalformed(final String target) throws IOException {
        when(transport.execute(any())).thenReturn(redirect(HttpStatus.FOUND, target));

        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            final HttpCall call = HttpCall.get("/user");
            thrown = catchThrowable(() -> client.execute(call));
        }

        assertThat(thrown).isInstanceOf(GitLabApiException.class).hasMessageContaining("malformed");
        verify(transport, times(1)).execute(any());
    }

    @Test
    void get_shouldThrow_whenRedirectSchemeIsNotHttp() throws IOException {
        when(transport.execute(any())).thenReturn(redirect(HttpStatus.FOUND, "ftp://example.com/x"));

        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            final HttpCall call = HttpCall.get("/user");
            thrown = catchThrowable(() -> client.execute(call));
        }

        assertThat(thrown).isInstanceOf(GitLabApiException.class).hasMessage("redirect to unsupported scheme");
        verify(transport, times(1)).execute(any());
    }

    @Test
    void getWithoutFollowingRedirects_shouldReturnResponse_whenSuccessful() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());

        final HttpResponse response;
        try (final GitLabClient client = newClient()) {
            response = getWithoutFollowingRedirects(client, "/projects/1/members/2", Map.of(), HttpHeaders.empty());
        }

        assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.code());
    }

    @Test
    void getWithoutFollowingRedirects_shouldThrow_whenResponseIsFound() throws IOException {
        when(transport.execute(any())).thenReturn(redirect(HttpStatus.FOUND, API + "/other"));

        final Throwable thrown;
        try (final GitLabClient client = newClient()) {
            thrown = catchThrowable(
                    () -> getWithoutFollowingRedirects(client, "/projects/1/members/2", Map.of(), HttpHeaders.empty()));
        }

        assertThat(thrown).isInstanceOf(GitLabApiException.class);
        verify(transport, times(1)).execute(any());
    }

    @Test
    void get_shouldMergeHeadersInOrder_whenDefaultsAndOverlayPresent() throws IOException {
        when(transport.execute(any())).thenReturn(okResponse());
        final GitLabClientConfiguration config = TestClients.configurationBuilder(GITLAB_BASE)
                .settings(s -> s.defaultHeaders(HttpHeaders.of("X-Order", "default", "X-Keep", "kept")))
                .build();

        try (final GitLabClient client = TestGitLabClients.raw(transport, config, TestClients.auth())) {
            get(client, "/user", Map.of(), HttpHeaders.of("X-Order", "overlay"));
        }

        final HttpRequest request = captureSingleRequest();
        assertSoftly(softly -> {
            softly.assertThat(request.headers().get("X-Order")).contains("overlay");
            softly.assertThat(request.headers().get("X-Keep")).contains("kept");
        });
    }

    private Throwable locationFailure() {
        try (final GitLabClient client = newClient()) {
            final GitLabCaller caller = TestClients.caller(client);
            final HttpCall call = HttpCall.get(ARCHIVE_PATH);
            return catchThrowable(() -> caller.location(call));
        }
    }

    private static void assertRedirectMetadata(
            final Throwable thrown, final HttpStatus status, final HttpMethod method, final String uri) {
        assertThat(thrown).isInstanceOf(GitLabApiException.class);
        final GitLabApiException error = (GitLabApiException) thrown;
        assertSoftly(softly -> {
            softly.assertThat(error.statusCode()).isEqualTo(status.code());
            softly.assertThat(error.method()).contains(method);
            softly.assertThat(error.uri()).contains(URI.create(uri));
        });
    }

    private static HttpHeaders locationHeader(final String target) {
        return HttpHeaders.ofLists(Map.of(LOCATION, List.of(target)));
    }

    private static HttpResponse redirect(final HttpStatus status, final String target) {
        return new HttpResponse(status.code(), locationHeader(target), HttpBody.absent());
    }

    private GitLabClient newClient() {
        return TestGitLabClients.raw(transport, configuration(), TestClients.auth());
    }

    private static GitLabClientConfiguration configuration() {
        return TestClients.configurationBuilder(GITLAB_BASE).build();
    }

    private static HttpResponse okResponse() {
        return new HttpResponse(HttpStatus.OK.code(), HttpHeaders.empty(), HttpBody.absent());
    }

    private HttpRequest captureSingleRequest() throws IOException {
        final ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(transport).execute(captor.capture());
        return captor.getValue();
    }
}
