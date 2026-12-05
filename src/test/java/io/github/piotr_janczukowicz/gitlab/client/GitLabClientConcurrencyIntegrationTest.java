package io.github.piotr_janczukowicz.gitlab.client;

import io.github.piotr_janczukowicz.testsupport.client.AbstractConcurrencyIntegrationTest;
import io.github.piotr_janczukowicz.testsupport.client.WireVendor;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;

class GitLabClientConcurrencyIntegrationTest extends AbstractConcurrencyIntegrationTest<GitLabClient> {

    private static final int THREADS = 8;
    private static final int PATHS = 10;
    private static final int ROUNDS = 5;

    record Thing(String name) {}

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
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
