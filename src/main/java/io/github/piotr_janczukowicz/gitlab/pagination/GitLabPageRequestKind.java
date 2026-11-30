package io.github.piotr_janczukowicz.gitlab.pagination;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

/** The kinds of page request that a list endpoint can accept. */
public enum GitLabPageRequestKind {
    /** No pagination parameter: the server's defaults apply. */
    NONE,

    /** A page by number. */
    PAGE,

    /** A keyset request, with the cursor in the link that each response names. */
    KEYSET;

    /**
     * The kind of a request.
     *
     * @param request the request
     * @return its kind
     * @throws NullPointerException if {@code request} is {@code null}
     */
    public static GitLabPageRequestKind of(final GitLabPageRequest request) {
        requireNonNull(request, "request");
        return switch (request) {
            case final GitLabNoneRequest ignored -> NONE;
            case final GitLabPageNumberRequest ignored -> PAGE;
            case final GitLabKeysetRequest ignored -> KEYSET;
        };
    }
}
