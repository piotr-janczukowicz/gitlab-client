package io.github.piotr_janczukowicz.gitlab;

public final class GitLabHeaders {

    /**
     * Makes an administrator's request act as another user, by user ID or username (<a
     * href="https://docs.gitlab.com/api/rest/authentication/">authentication</a>, section "Sudo"). The response depends
     * on it, so the client's response cache is keyed by it.
     */
    public static final String SUDO = "Sudo";

    public static final String RATE_LIMIT_LIMIT = "RateLimit-Limit";

    public static final String RATE_LIMIT_REMAINING = "RateLimit-Remaining";

    public static final String RATE_LIMIT_RESET = "RateLimit-Reset";

    public static final String RATE_LIMIT_NAME = "RateLimit-Name";

    /** Identifies a request in GitLab's logs. */
    public static final String REQUEST_ID = "X-Request-Id";

    public static final String NEXT_PAGE = "X-Next-Page";

    public static final String TOTAL = "X-Total";

    private GitLabHeaders() {
        throw new UnsupportedOperationException("Utility class");
    }
}
