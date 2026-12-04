package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.pagination.GitLabNoneRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabOffsetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequestKind;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.pagination.PaginationConfiguration;
import io.github.piotr_janczukowicz.pagination.internal.ListShape;
import io.github.piotr_janczukowicz.pagination.internal.ListWalks;
import io.github.piotr_janczukowicz.pagination.internal.PageQuery;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** The query parameters that a GitLab page request adds to a list call. */
public final class GitLabListQueries {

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
    public static HttpCall pageParameters(
            final HttpCall call,
            final GitLabPageRequest request,
            final Set<GitLabPageRequestKind> kinds,
            final PaginationConfiguration pagination) {
        requireNonNull(call, "call");
        ListShape.requireKind(
                GitLabPageRequestKind.of(requireNonNull(request, "request")), GitLabPageRequestKind.NONE, kinds);
        return ListWalks.withPageParameters(call, queryOf(request), pagination);
    }

    /**
     * The walk's view of a page request.
     *
     * @param request the page to start at
     * @return the query: the parameters that name the page, the page size the request names, whether it asks for no
     *     paging, and the page number it starts at, which is 1 for a request that names none
     * @throws NullPointerException if {@code request} is {@code null}
     */
    public static PageQuery queryOf(final GitLabPageRequest request) {
        requireNonNull(request, "request");
        final Map<String, String> parameters = new LinkedHashMap<>();
        request.addQuery(parameters);
        final int firstPage = request instanceof final GitLabOffsetRequest numbered ? numbered.page() : 1;
        return new PageQuery(parameters, request.perPage(), request instanceof GitLabNoneRequest, firstPage);
    }
}
