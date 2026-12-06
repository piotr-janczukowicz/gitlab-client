package io.github.piotr_janczukowicz.gitlab.client.ratelimit;

/**
 * Receives the rate-limit quota that GitLab reports. The listener is called for each response that carries it, on the
 * thread that received the response. It should return quickly. A failure it throws is logged and does not affect the
 * call. A call that sets its own {@code Authorization}, {@code PRIVATE-TOKEN} or {@code JOB-TOKEN} header is not
 * observed: it is kept under that credential, apart from the client's. A response that the client replays for a rate
 * limit still in force is not reported either.
 */
@FunctionalInterface
public interface GitLabRateLimitListener {

    /**
     * Called with the quota of a response.
     *
     * @param snapshot the quota that the response reported
     */
    void onRateLimit(GitLabRateLimitSnapshot snapshot);
}
