package io.github.piotr_janczukowicz.gitlab.pagination;

import org.jspecify.annotations.Nullable;

/** A request that sends no pagination parameter, so the server's defaults apply. */
record GitLabNoneRequest() implements GitLabPageRequest {

    @Override
    public @Nullable Integer pageSize() {
        return null;
    }
}
