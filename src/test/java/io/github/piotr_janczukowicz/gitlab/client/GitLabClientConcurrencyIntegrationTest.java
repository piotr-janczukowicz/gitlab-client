package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.http.HttpHeaderNames.CONTENT_TYPE;
import static io.github.piotr_janczukowicz.http.HttpMethod.GET;
import static io.github.piotr_janczukowicz.http.HttpStatus.NOT_FOUND;
import static io.github.piotr_janczukowicz.http.HttpStatus.OK;
import static io.github.piotr_janczukowicz.test.http.StubHttpServer.status;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabNotFoundException;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.testsupport.client.AbstractConcurrencyIntegrationTest;
import io.github.piotr_janczukowicz.testsupport.client.WireVendor;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;

class GitLabClientConcurrencyIntegrationTest extends AbstractConcurrencyIntegrationTest<GitLabClient> {

    private static final int THREADS = 8;
    private static final int PATHS = 10;
    private static final int ROUNDS = 5;

    record Thing(String name) {}

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
    }

    @Test
    void fetch_shouldReturnEachCallersOwnResponse_whenClientIsSharedByManyThreads() throws Exception {
        for (int i = 0; i < PATHS; i++) {
            stub(
                    GET,
                    "/thing/" + i,
                    status(OK)
                            .header(CONTENT_TYPE, "application/json")
                            .body(("{\"name\":\"n" + i + "\"}").getBytes(StandardCharsets.UTF_8)));
        }
        stub(GET, "/missing", status(NOT_FOUND));
        final GitLabCaller caller = GitLabCaller.of(client());

        final List<String> failures = runConcurrently(THREADS, thread -> () -> {
            final List<String> problems = new ArrayList<>();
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

        assertThat(failures).isEmpty();
    }

    @Test
    void send_shouldRetryEachCallerIndependently_whenRateLimitedConcurrently() throws Exception {
        for (int thread = 0; thread < THREADS; thread++) {
            stub(
                    GET,
                    "/flaky/" + thread,
                    vendor().rateLimited(Duration.ZERO, Instant.now(), 0),
                    status(OK)
                            .header(CONTENT_TYPE, "application/json")
                            .body(("{\"name\":\"t" + thread + "\"}").getBytes(StandardCharsets.UTF_8)));
        }
        final GitLabCaller caller = GitLabCaller.of(client());

        final List<String> failures = runConcurrently(THREADS, thread -> () -> {
            final Thing thing = caller.fetch(HttpCall.get("/flaky/" + thread), Thing.class);
            return thing.equals(new Thing("t" + thread)) ? List.of() : List.of("thread " + thread + " got " + thing);
        });

        assertThat(failures).isEmpty();
        for (int thread = 0; thread < THREADS; thread++) {
            assertThat(requestCount(GET, "/flaky/" + thread)).isEqualTo(2);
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
