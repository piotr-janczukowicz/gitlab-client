package io.github.piotr_janczukowicz.gitlab.pagination;

public enum GitLabPageRequestKind {
    NONE,

    OFFSET,

    KEYSET;

    /**
     * The kind of a request.
     *
     * @param request the request
     * @return its kind
     * @throws NullPointerException if {@code request} is {@code null}
     */
    public static GitLabPageRequestKind of(final GitLabPageRequest request) {
        return switch (request) {
            case GitLabNoneRequest ignored -> NONE;
            case GitLabOffsetRequest ignored -> OFFSET;
            case GitLabKeysetRequest ignored -> KEYSET;
        };
    }
}
