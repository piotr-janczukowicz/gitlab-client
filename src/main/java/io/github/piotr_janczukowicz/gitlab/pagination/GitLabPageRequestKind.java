package io.github.piotr_janczukowicz.gitlab.pagination;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

public enum GitLabPageRequestKind {
    NONE,

    PAGE,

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
