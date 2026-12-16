package io.github.piotr_janczukowicz.gitlab.client;

import io.github.piotr_janczukowicz.gitlab.pagination.GitLabKeysetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageNumberRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequestKind;
import io.github.piotr_janczukowicz.pagination.internal.PageRequestBinding;
import java.util.Map;
import java.util.OptionalInt;

/**
 * How a GitLab page request becomes a page kind and the query parameters of a list call: a page number request sends
 * {@code page}, a keyset request sends {@code pagination=keyset}, {@code order_by} and {@code sort}, and the page size
 * goes in {@code per_page}.
 */
enum GitLabListQueries implements PageRequestBinding<GitLabPageRequest, GitLabPageRequestKind> {
    INSTANCE;

    @Override
    public GitLabPageRequestKind none() {
        return GitLabPageRequestKind.NONE;
    }

    @Override
    public GitLabPageRequestKind kindOf(final GitLabPageRequest request) {
        return GitLabPageRequestKind.of(request);
    }

    @Override
    public OptionalInt pageSize(final GitLabPageRequest request) {
        final Integer size = request.pageSize();
        return size == null ? OptionalInt.empty() : OptionalInt.of(size);
    }

    @Override
    public void addQuery(final GitLabPageRequest request, final Map<String, String> query) {
        switch (request) {
            case final GitLabPageNumberRequest numbered ->
                query.put(GitLabListSpec.PAGE_PARAM, String.valueOf(numbered.page()));
            case final GitLabKeysetRequest keyset -> {
                query.put("pagination", "keyset");
                query.put("order_by", keyset.orderBy());
                query.put("sort", keyset.sort());
            }
            default -> {
                // The server's defaults apply: there is nothing to add.
            }
        }
    }

    @Override
    public int firstPage(final GitLabPageRequest request) {
        return request instanceof final GitLabPageNumberRequest numbered ? numbered.page() : 1;
    }

    @Override
    public String pageSizeParameter() {
        return "per_page";
    }
}
