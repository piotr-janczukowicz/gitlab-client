package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.http.HttpMethod.GET;
import static io.github.piotr_janczukowicz.http.HttpMethod.POST;
import static io.github.piotr_janczukowicz.http.HttpStatus.NOT_FOUND;
import static io.github.piotr_janczukowicz.http.HttpStatus.OK;
import static io.github.piotr_janczukowicz.test.http.StubHttpServer.status;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabNotFoundException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabRateLimitException;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitListener;
import io.github.piotr_janczukowicz.gitlab.client.ratelimit.GitLabRateLimitSnapshot;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.test.http.StubHttpServer.StubResponse;
import io.github.piotr_janczukowicz.testsupport.client.AbstractRateLimitIntegrationTest;
import io.github.piotr_janczukowicz.testsupport.client.WireOptions;
import io.github.piotr_janczukowicz.testsupport.client.WireVendor;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

class GitLabClientRateLimitIntegrationTest extends AbstractRateLimitIntegrationTest<GitLabClient> {

    private static final byte[] EMPTY_OBJECT = "{}".getBytes(StandardCharsets.UTF_8);
    private static final long RESET_SECONDS = 1_767_225_600L;

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
    }

    private static StubResponse withQuota(final StubResponse response, final int left, final String name) {
        return response.header("RateLimit-Limit", "600")
                .header("RateLimit-Remaining", String.valueOf(left))
                .header("RateLimit-Reset", String.valueOf(RESET_SECONDS))
                .header("RateLimit-Name", name);
    }

    private GitLabClient listening(final GitLabRateLimitListener listener) {
        return GitLabClients.create(
                GitLabAuthenticationProviders.personalToken(
                        WireOptions.defaults().token()),
                GitLabWireVendor.USER_AGENT,
                GitLabWireVendor.configurationBuilder(HTTP.baseUri(), WireOptions.defaults())
                        .rateLimitListener(listener)
                        .build());
    }

    @Test
    void lastRateLimit_shouldReportTheQuotaOfTheNamedThrottle_whenResponseIsSuccessful() throws Exception {
        stub(GET, "/user", withQuota(status(OK).body(EMPTY_OBJECT), 590, "throttle_authenticated_api"));
        final GitLabClient client = client();
        assertThat(client.lastRateLimit("throttle_authenticated_api")).isEmpty();

        client.execute(HttpCall.get("/user"));

        final GitLabRateLimitSnapshot snapshot =
                client.lastRateLimit("throttle_authenticated_api").orElseThrow();
        assertSoftly(softly -> {
            softly.assertThat(snapshot.remaining()).isEqualTo(590);
            softly.assertThat(snapshot.limit()).isEqualTo(600);
            softly.assertThat(snapshot.resetAt()).isEqualTo(Instant.ofEpochSecond(RESET_SECONDS));
            softly.assertThat(client.lastRateLimits()).containsOnlyKeys("throttle_authenticated_api");
            softly.assertThat(client.lastRateLimit()).contains(snapshot);
        });
    }

    @Test
    void lastRateLimit_shouldUseTheUnknownName_whenTheResponseNamesNoThrottle() throws Exception {
        stub(
                GET,
                "/user",
                status(OK)
                        .header("RateLimit-Limit", "600")
                        .header("RateLimit-Remaining", "10")
                        .header("RateLimit-Reset", String.valueOf(RESET_SECONDS))
                        .body(EMPTY_OBJECT));
        final GitLabClient client = client();

        client.execute(HttpCall.get("/user"));

        assertThat(client.lastRateLimits()).containsOnlyKeys(GitLabRateLimitSnapshot.UNKNOWN_NAME);
    }

    @Test
    void lastRateLimit_shouldBeUpdated_whenResponseIsAnError() {
        stub(GET, "/missing", withQuota(status(NOT_FOUND), 400, "throttle_authenticated_api"));
        final GitLabClient client = client();

        final Throwable thrown = catchThrowable(() -> client.execute(HttpCall.get("/missing")));

        assertSoftly(softly -> {
            softly.assertThat(thrown).isInstanceOf(GitLabNotFoundException.class);
            softly.assertThat(client.lastRateLimit("throttle_authenticated_api")
                            .orElseThrow()
                            .remaining())
                    .isEqualTo(400);
        });
    }

    @Test
    void listener_shouldReceiveQuotaOfEachResponse_whenBuiltWithListener() throws Exception {
        stub(GET, "/user", withQuota(status(OK).body(EMPTY_OBJECT), 590, "throttle_authenticated_api"));
        final List<GitLabRateLimitSnapshot> seen = new CopyOnWriteArrayList<>();

        try (GitLabClient client = listening(seen::add)) {
            client.execute(HttpCall.get("/user"));
            client.execute(HttpCall.get("/user"));
        }

        assertThat(seen).hasSize(2);
    }

    @Test
    void lastRateLimits_shouldBeEmpty_whenResponseHasNoQuotaHeaders() throws Exception {
        stub(GET, "/plain", status(OK).body(EMPTY_OBJECT));
        final GitLabClient client = client();

        client.execute(HttpCall.get("/plain"));

        assertThat(client.lastRateLimits()).isEmpty();
    }

    @Test
    void execute_shouldNotTreatAForbiddenAsARateLimit_whenItCarriesRetryAfter() {
        stub(GET, "/forbidden", status(403).header("Retry-After", "1").header("RateLimit-Remaining", "0"));
        final GitLabClient client = client();

        final Throwable thrown = catchThrowable(() -> client.execute(HttpCall.get("/forbidden")));

        assertSoftly(softly -> {
            softly.assertThat(thrown)
                    .isExactlyInstanceOf(
                            io.github.piotr_janczukowicz.gitlab.client.exception.GitLabForbiddenException.class);
            softly.assertThat(requestCount(GET, "/forbidden")).isEqualTo(1);
        });
    }

    @Test
    void send_shouldHoldOnlyTheMethodAndPathThatWereLimited_whenA429HasNoRateLimitHeaders() throws Exception {
        stub(POST, "/projects", status(429).header("Retry-After", "86400"));
        stub(GET, "/projects/1", status(OK).body(EMPTY_OBJECT));
        final GitLabCaller caller = GitLabCaller.of(client());

        final Throwable creation = catchThrowable(() -> caller.send(HttpCall.post("/projects")));
        final int read = caller.send(HttpCall.get("/projects/1")).statusCode();
        final Throwable creationAgain = catchThrowable(() -> caller.send(HttpCall.post("/projects")));

        assertSoftly(softly -> {
            softly.assertThat(creation).isInstanceOf(GitLabRateLimitException.class);
            softly.assertThat(read).isEqualTo(OK.code());
            softly.assertThat(creationAgain)
                    .isInstanceOfSatisfying(
                            GitLabRateLimitException.class,
                            limited -> assertThat(limited.isBlockedLocally()).isTrue());
            softly.assertThat(requestCount(POST, "/projects")).isEqualTo(1);
        });
    }
}
