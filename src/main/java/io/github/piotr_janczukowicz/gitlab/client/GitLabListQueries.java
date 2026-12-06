package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.pagination.GitLabKeysetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageNumberRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequestKind;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.pagination.PaginationConfiguration;
import io.github.piotr_janczukowicz.pagination.internal.ListWalks;
import io.github.piotr_janczukowicz.pagination.internal.PageQuery;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Consumer;

/** The query parameters that a GitLab page request adds to a list call. */
final class GitLabListQueries {

    private GitLabListQueries() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Adds the page parameters of a request to a call that is sent once, not as a walk.
     *
     * @param call the call
     * @param request the page to ask for
     * @param kinds the kinds of request the endpoint accepts besides one without parameters
     * @param pagination the page size of a request that names none
     * @return new call
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the endpoint does not accept this kind of request, the request names a page
     *     size above {@value PaginationConfiguration#MAX_PER_PAGE}, or the query already holds a parameter that the
     *     request sets
     */
    static HttpCall pageParameters(
            final HttpCall call,
            final GitLabPageRequest request,
            final Set<GitLabPageRequestKind> kinds,
            final PaginationConfiguration pagination) {
        requireNonNull(call, "call");
        return ListWalks.pageParameters(
                call,
                GitLabPageRequestKind.of(requireNonNull(request, "request")),
                GitLabPageRequestKind.NONE,
                kinds,
                queryOf(request),
                pagination);
    }

    /**
     * The walk's view of a page request.
     *
     * @param request the page to start at
     * @return the query: the parameters that name the page, the page size the request names, whether it asks for no
     *     paging, and the page number it starts at, which is 1 for a request that names none
     * @throws NullPointerException if {@code request} is {@code null}
     */
    static PageQuery queryOf(final GitLabPageRequest request) {
        requireNonNull(request, "request");
        return ListWalks.pageQuery(
                parameters(request),
                perPage(request),
                GitLabPageRequestKind.of(request) == GitLabPageRequestKind.NONE,
                request instanceof final GitLabPageNumberRequest numbered ? numbered.page() : 1);
    }

    static OptionalInt perPage(final GitLabPageRequest request) {
        final Integer size = request.pageSize();
        return size == null ? OptionalInt.empty() : OptionalInt.of(size);
    }

    private static Consumer<Map<String, String>> parameters(final GitLabPageRequest request) {
        return query -> {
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
        };
    }
}
