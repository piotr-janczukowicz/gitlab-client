package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.http.HttpHeaderNames.CONTENT_TYPE;
import static io.github.piotr_janczukowicz.test.http.StubHttpServer.status;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabApiException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabForbiddenException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabNotFoundException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabRateLimitException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabUnauthorizedException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabValidationException;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitSnapshot;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPage;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.client.AbstractHttpCaller;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.HttpException;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProvider;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;
import io.github.piotr_janczukowicz.http.transport.HttpTransportConfiguration;
import io.github.piotr_janczukowicz.json.JsonTypes;
import io.github.piotr_janczukowicz.test.http.StubHttpServer.StubResponse;
import io.github.piotr_janczukowicz.testsupport.client.CredentialCase;
import io.github.piotr_janczukowicz.testsupport.client.ErrorCase;
import io.github.piotr_janczukowicz.testsupport.client.WireList;
import io.github.piotr_janczukowicz.testsupport.client.WireOptions;
import io.github.piotr_janczukowicz.testsupport.client.WireVendor;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.Stream;

public final class GitLabWireVendor implements WireVendor<GitLabClient> {

    public static final GitLabWireVendor INSTANCE = new GitLabWireVendor();

    public static final String USER_AGENT = "gitlab-test/1.0";

    private static final String API_ROOT = "/api/v4";
    private static final String THROTTLE = "throttle_authenticated_api";
    private static final String SUDO_USER = "alice";
    private static final String REQUEST_ID = "req-7f3a";

    private GitLabWireVendor() {}

    record Item(long id) {}

    @Override
    public GitLabClient client(final URI server, final WireOptions options) {
        return client(server, options, AuthenticationProviders.bearer(options.token()), HttpHeaders.empty());
    }

    public static GitLabClient client(
            final URI server,
            final WireOptions options,
            final AuthenticationProvider authentication,
            final HttpHeaders defaultHeaders) {
        return GitLabClients.create(
                authentication,
                GitLabWireVendor.USER_AGENT,
                configurationBuilder(server, options)
                        .defaultHeaders(HttpHeaders.of(options.defaultHeaders()).merge(defaultHeaders))
                        .build());
    }

    public static GitLabClientConfiguration.Builder configurationBuilder(final URI server, final WireOptions options) {
        final HttpTransportConfiguration transport = HttpTransportConfiguration.builder()
                .maxSlotWait(options.maxSlotWait())
                .connectTimeout(options.connectTimeout())
                .responseTimeout(options.responseTimeout())
                .maxResponseBytes(options.maxResponseBytes())
                .maxConcurrentRequests(options.maxConcurrentRequests())
                .build();
        return GitLabClientConfiguration.builder()
                .baseUri(server)
                .transport(transport)
                .retry(options.retry())
                .pagination(options.pagination())
                .mutationInterval(options.mutationInterval())
                .defaultHeaders(HttpHeaders.of(options.defaultHeaders()));
    }

    @Override
    public AbstractHttpCaller caller(final GitLabClient client) {
        return GitLabCaller.of(client);
    }

    @Override
    public String graphqlPath() {
        return "/api/graphql";
    }

    @Override
    public HttpCall graphqlCall(final GitLabClient client) {
        return GitLabCaller.of(client).graphql();
    }

    @Override
    public String apiRoot() {
        return API_ROOT;
    }

    @Override
    public List<CredentialCase<GitLabClient>> credentialCases() {
        final WireOptions options = WireOptions.defaults();
        final String token = options.token();
        return List.of(
                credential(
                        "bearer",
                        GitLabAuthenticationProviders.personalToken(token),
                        HttpHeaders.empty(),
                        Map.of("Authorization", "Bearer " + token)),
                credential(
                        "JOB-TOKEN",
                        GitLabAuthenticationProviders.jobToken(token),
                        HttpHeaders.empty(),
                        Map.of("JOB-TOKEN", token)),
                credential(
                        "PRIVATE-TOKEN",
                        AuthenticationProviders.header("PRIVATE-TOKEN", token),
                        HttpHeaders.empty(),
                        Map.of("PRIVATE-TOKEN", token)),
                credential(
                        "Sudo",
                        GitLabAuthenticationProviders.personalToken(token),
                        HttpHeaders.of("Sudo", SUDO_USER),
                        Map.of("Authorization", "Bearer " + token, "Sudo", SUDO_USER)));
    }

    private static CredentialCase<GitLabClient> credential(
            final String name,
            final AuthenticationProvider authentication,
            final HttpHeaders defaultHeaders,
            final Map<String, String> sentHeaders) {
        return new CredentialCase<>(
                name, server -> client(server, WireOptions.defaults(), authentication, defaultHeaders), sentHeaders);
    }

    @Override
    public List<ErrorCase> errorCases() {
        return Stream.of(400, 401, 403, 404, 409, 410, 422, 429, 500, 502, 503)
                .flatMap(code -> Stream.of(withBody(code), withoutBody(code)))
                .toList();
    }

    private static ErrorCase withBody(final int code) {
        final boolean fieldErrors = code == 422;
        final String body =
                fieldErrors ? "{\"message\":{\"title\":[\"is missing\"]}}" : "{\"message\":\"failed-" + code + "\"}";
        return new ErrorCase(
                code + " with a body",
                code,
                Map.of(CONTENT_TYPE, "application/json", GitLabHeaders.REQUEST_ID, REQUEST_ID),
                body,
                typeOf(code),
                fieldErrors ? "title is missing" : "failed-" + code,
                failure -> {
                    assertThat(((GitLabApiException) failure).requestId()).contains(REQUEST_ID);
                    if (fieldErrors) {
                        assertThat(((GitLabValidationException) failure).errors())
                                .singleElement()
                                .satisfies(error -> {
                                    assertThat(error.field()).isEqualTo("title");
                                    assertThat(error.messages()).containsExactly("is missing");
                                });
                    }
                });
    }

    private static ErrorCase withoutBody(final int code) {
        return new ErrorCase(code + " without a body", code, Map.of(), "", typeOf(code), "HTTP " + code);
    }

    private static Class<? extends GitLabApiException> typeOf(final int code) {
        return switch (code) {
            case 401 -> GitLabUnauthorizedException.class;
            case 403 -> GitLabForbiddenException.class;
            case 404 -> GitLabNotFoundException.class;
            case 422 -> GitLabValidationException.class;
            case 429 -> GitLabRateLimitException.class;
            default -> GitLabApiException.class;
        };
    }

    @Override
    public StubResponse rateLimited(final Duration retryAfter, final Instant reset, final int remaining) {
        final StubResponse response = quotaHeaders(status(429), remaining, reset)
                .header(CONTENT_TYPE, "application/json")
                .body("{\"message\":\"Retry later\"}".getBytes(StandardCharsets.UTF_8));
        return retryAfter.isZero() ? response : response.header("Retry-After", String.valueOf(retryAfter.toSeconds()));
    }

    @Override
    public StubResponse quota(final int remaining, final Instant reset) {
        return quotaHeaders(status(200), remaining, reset)
                .header(CONTENT_TYPE, "application/json")
                .body("{}".getBytes(StandardCharsets.UTF_8));
    }

    private static StubResponse quotaHeaders(final StubResponse response, final int remaining, final Instant reset) {
        return response.header("RateLimit-Limit", "600")
                .header("RateLimit-Observed", String.valueOf(600 - remaining))
                .header("RateLimit-Remaining", String.valueOf(remaining))
                .header("RateLimit-Reset", String.valueOf(reset.getEpochSecond()))
                .header("RateLimit-Name", THROTTLE);
    }

    @Override
    public OptionalInt lastRemaining(final GitLabClient client) {
        return client.lastRateLimit()
                .map(GitLabRateLimitSnapshot::remaining)
                .map(OptionalInt::of)
                .orElse(OptionalInt.empty());
    }

    @Override
    public WireList list(final GitLabClient client, final HttpCall call) throws IOException {
        final GitLabPage<Item> first = GitLabCaller.of(client)
                .list(call, GitLabPageRequest.byPage(), GitLabListSpec.pages(JsonTypes.listOf(Item.class)));
        return new GitLabList(first);
    }

    @Override
    public void checkRateLimitException(final HttpException thrown, final Instant reset) {
        final GitLabRateLimitException limited = (GitLabRateLimitException) thrown;
        final Instant resetAt = reset.truncatedTo(ChronoUnit.SECONDS);
        assertThat(limited.rateLimit()).hasValueSatisfying(snapshot -> {
            assertThat(snapshot.resetAt()).isEqualTo(resetAt);
            assertThat(snapshot.name()).isEqualTo(THROTTLE);
        });
        assertThat(limited.limitName()).contains(THROTTLE);
        assertThat(limited.retryAt())
                .hasValueSatisfying(
                        retryAt -> assertThat(Duration.between(resetAt, retryAt).abs())
                                .isLessThanOrEqualTo(Duration.ofSeconds(1)));
        assertThat(limited.isBlockedLocally()).isFalse();
    }

    @Override
    public Class<GitLabRateLimitException> rateLimitException() {
        return GitLabRateLimitException.class;
    }

    @Override
    public Map<String, String> standardHeaders() {
        return Map.of("Accept", "application/json", "User-Agent", USER_AGENT);
    }

    @Override
    public Class<GitLabApiException> apiException() {
        return GitLabApiException.class;
    }

    @Override
    public Class<GitLabNotFoundException> notFoundException() {
        return GitLabNotFoundException.class;
    }

    private record GitLabList(GitLabPage<Item> page) implements WireList {

        @Override
        public List<Long> ids() {
            return page.items().stream().map(Item::id).toList();
        }

        @Override
        public int pageCount() {
            return page.pageCount();
        }

        @Override
        public Optional<WireList> next() throws IOException {
            return page.next().map(GitLabList::new);
        }

        @Override
        public List<Long> all() throws IOException {
            return page.all().stream().map(Item::id).toList();
        }

        @Override
        public Stream<Long> stream() {
            return page.stream().map(Item::id);
        }
    }
}
