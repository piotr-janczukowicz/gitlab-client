package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.http.HttpHeaderNames.CONTENT_TYPE;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.RETRY_AFTER;
import static io.github.piotr_janczukowicz.http.HttpMethod.GET;
import static io.github.piotr_janczukowicz.http.HttpStatus.NOT_FOUND;
import static io.github.piotr_janczukowicz.http.HttpStatus.OK;
import static io.github.piotr_janczukowicz.http.HttpStatus.TOO_MANY_REQUESTS;
import static io.github.piotr_janczukowicz.test.http.StubHttpServer.status;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabNotFoundException;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;
import io.github.piotr_janczukowicz.http.transport.HttpTransportConfiguration;
import io.github.piotr_janczukowicz.http.transport.RetryConfiguration;
import io.github.piotr_janczukowicz.test.http.ScriptedHttpServer;
import io.github.piotr_janczukowicz.test.http.StubHttpServer;
import io.github.piotr_janczukowicz.testsupport.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.parallel.Isolated;

@IntegrationTest
@Isolated
class GitLabClientConcurrencyIntegrationTest {

    private static final String AGENT = "gitlab-test/1.0";
    private static final String API = "/api/v4";
    private static final int THREADS = 8;
    private static final int PATHS = 10;
    private static final int ROUNDS = 5;
    private static final int SPINS = 2_000;
    private static final Duration HOLD = Duration.ofMillis(20);

    @RegisterExtension
    static final StubHttpServer HTTP = new StubHttpServer();

    record Thing(String name) {}

    @Test
    void fetch_shouldReturnEachCallersOwnResponse_whenClientIsSharedByManyThreads() throws Exception {
        for (int i = 0; i < PATHS; i++) {
            HTTP.stub(
                    GET,
                    API + "/thing/" + i,
                    status(OK)
                            .header(CONTENT_TYPE, "application/json")
                            .body(("{\"name\":\"n" + i + "\"}").getBytes(StandardCharsets.UTF_8)));
        }
        HTTP.stub(GET, API + "/missing", status(NOT_FOUND));

        final List<String> failures;
        try (GitLabClient client = GitLabClients.create(
                AuthenticationProviders.bearer("token"),
                AGENT,
                GitLabClientConfiguration.builder().baseUri(HTTP.baseUri()).build())) {
            failures = runConcurrently(THREADS, thread -> () -> {
                final List<String> problems = new ArrayList<>();
                final GitLabCaller caller = GitLabCaller.of(client);
                final HttpCall missing = HttpCall.get("/missing");
                for (int round = 0; round < ROUNDS; round++) {
                    for (int i = 0; i < PATHS; i++) {
                        final int index = (i + thread) % PATHS;
                        final Thing thing = caller.fetch(HttpCall.get("/thing/" + index), Thing.class);
                        if (!thing.equals(new Thing("n" + index))) {
                            problems.add("thread " + thread + " asked /thing/" + index + " and got " + thing);
                        }
                    }
                    final Throwable thrown = catchThrowable(() -> caller.send(missing));
                    if (!(thrown instanceof GitLabNotFoundException)) {
                        problems.add("thread " + thread + " expected not found for /missing but got " + thrown);
                    }
                }
                return problems;
            });
        }

        assertThat(failures).isEmpty();
    }

    @Test
    void send_shouldRetryEachCallerIndependently_whenRateLimitedConcurrently() throws Exception {
        for (int thread = 0; thread < THREADS; thread++) {
            HTTP.stub(
                    GET,
                    API + "/flaky/" + thread,
                    status(TOO_MANY_REQUESTS).header(RETRY_AFTER, "0"),
                    status(OK)
                            .header(CONTENT_TYPE, "application/json")
                            .body(("{\"name\":\"t" + thread + "\"}").getBytes(StandardCharsets.UTF_8)));
        }
        final RetryConfiguration retry = RetryConfiguration.builder()
                .rateLimitJitter(Duration.ZERO)
                .clockSkewMargin(Duration.ZERO)
                .minRateLimitWait(Duration.ZERO)
                .build();

        final List<String> failures;
        try (GitLabClient client = GitLabClients.create(
                AuthenticationProviders.bearer("token"),
                AGENT,
                GitLabClientConfiguration.builder()
                        .baseUri(HTTP.baseUri())
                        .retry(retry)
                        .build())) {
            failures = runConcurrently(THREADS, thread -> () -> {
                final Thing thing = GitLabCaller.of(client).fetch(HttpCall.get("/flaky/" + thread), Thing.class);
                return thing.equals(new Thing("t" + thread))
                        ? List.of()
                        : List.of("thread " + thread + " got " + thing);
            });
        }

        assertThat(failures).isEmpty();
        for (int thread = 0; thread < THREADS; thread++) {
            HTTP.verifyRequested(GET, API + "/flaky/" + thread, 2);
        }
    }

    @Test
    void execute_shouldRunOneRequestAtATime_whenMaxConcurrentRequestsIsOne() throws Exception {
        final AtomicInteger inFlight = new AtomicInteger();
        final AtomicInteger peak = new AtomicInteger();
        try (ScriptedHttpServer server = new ScriptedHttpServer((call, exchange) -> {
            peak.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
            for (int spin = 0; spin < SPINS; spin++) {
                Thread.onSpinWait();
            }
            inFlight.decrementAndGet();
            exchange.sendResponseHeaders(200, -1);
        })) {
            runCallers(
                    8,
                    local(server)
                            .transport(HttpTransportConfiguration.builder()
                                    .maxConcurrentRequests(1)
                                    .build())
                            .build());

            assertThat(peak.get()).isEqualTo(1);
        }
    }

    @Test
    void execute_shouldAllowTenRequestsInFlight_whenMaxConcurrentRequestsIsTen() throws Exception {
        final AtomicInteger inFlight = new AtomicInteger();
        final AtomicInteger peak = new AtomicInteger();
        final CountDownLatch full = new CountDownLatch(10);
        try (ScriptedHttpServer server = new ScriptedHttpServer((call, exchange) -> {
            peak.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
            full.countDown();
            try {
                full.await(2, TimeUnit.SECONDS);
                holdFor(HOLD);
            } finally {
                inFlight.decrementAndGet();
            }
            exchange.sendResponseHeaders(200, -1);
        })) {
            runCallers(
                    60,
                    local(server)
                            .transport(HttpTransportConfiguration.builder()
                                    .maxConcurrentRequests(10)
                                    .build())
                            .build());

            assertThat(peak.get()).isEqualTo(10);
        }
    }

    private static GitLabClientConfiguration.Builder local(final ScriptedHttpServer server) {
        return GitLabClientConfiguration.builder().baseUri(server.uri()).allowInsecureHttp(true);
    }

    private static void runCallers(final int callers, final GitLabClientConfiguration configuration) throws Exception {
        final ExecutorService executor = Executors.newFixedThreadPool(callers);
        final List<Future<HttpResponse>> results = new ArrayList<>();
        try (GitLabClient client =
                GitLabClients.create(AuthenticationProviders.bearer("token"), AGENT, configuration)) {
            for (int i = 0; i < callers; i++) {
                results.add(executor.submit(() -> client.execute(HttpCall.get("/user"))));
            }
            for (final Future<HttpResponse> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private static void holdFor(final Duration duration) {
        final long deadline = System.nanoTime() + duration.toNanos();
        while (System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
    }

    private static List<String> runConcurrently(final int threads, final IntFunction<Callable<List<String>>> task)
            throws Exception {
        final ExecutorService pool = Executors.newFixedThreadPool(threads);
        final CountDownLatch start = new CountDownLatch(1);
        try {
            final List<Future<List<String>>> futures = new ArrayList<>();
            for (int thread = 0; thread < threads; thread++) {
                final Callable<List<String>> work = task.apply(thread);
                futures.add(pool.submit(() -> {
                    start.await();
                    return work.call();
                }));
            }
            start.countDown();
            final List<String> all = new ArrayList<>();
            for (final Future<List<String>> future : futures) {
                all.addAll(future.get(60, TimeUnit.SECONDS));
            }
            return all;
        } finally {
            pool.shutdownNow();
        }
    }
}
