package io.github.piotr_janczukowicz.gitlab;

/** Names of the GitLab response and request headers that the client reads or sets. */
public final class GitLabHeaders {

    /**
     * Makes an administrator's request act as another user, by user ID or username (<a
     * href="https://docs.gitlab.com/api/rest/authentication/">authentication</a>, section "Sudo"). The response depends
     * on it, so the client's response cache is keyed by it.
     */
    public static final String SUDO = "Sudo";

    /** Requests the credential may send in the window of the most restrictive throttle. */
    public static final String RATE_LIMIT_LIMIT = "RateLimit-Limit";

    /** Requests left in that window. */
    public static final String RATE_LIMIT_REMAINING = "RateLimit-Remaining";

    /** When that window resets, as a Unix time in seconds. */
    public static final String RATE_LIMIT_RESET = "RateLimit-Reset";

    /** Name of the throttle that the other {@code RateLimit-*} headers describe. */
    public static final String RATE_LIMIT_NAME = "RateLimit-Name";

    /** Identifies a request in GitLab's logs. */
    public static final String REQUEST_ID = "X-Request-Id";

    /** Number of the next page of a page-number list; empty on the last page. */
    public static final String NEXT_PAGE = "X-Next-Page";

    /** Number of items of the whole list, when GitLab counts them. */
    public static final String TOTAL = "X-Total";

    /** Carries a personal, project or group access token as the credential of a request. */
    public static final String PRIVATE_TOKEN = "PRIVATE-TOKEN";

    /** Carries a CI/CD job token as the credential of a request. */
    public static final String JOB_TOKEN = "JOB-TOKEN";

    private GitLabHeaders() {
        throw new UnsupportedOperationException("Utility class");
    }
}
