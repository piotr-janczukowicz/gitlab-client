package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabTierException;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPage;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.client.HttpResourceApi;
import io.github.piotr_janczukowicz.json.JsonType;
import io.github.piotr_janczukowicz.uri.PathTemplate;
import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Base of the generated {@code GitLab*Api} classes, one per resource. A subclass builds a call from a path template
 * with {@code get}, {@code post}, {@code put}, {@code patch} and {@code delete}, which encode each value as one path
 * segment, so a project path such as {@code group/project} becomes {@code group%2Fproject}, and sends it through
 * {@link #caller}.
 */
public abstract class GitLabResourceApi extends HttpResourceApi {

    private static final String PARAM_REQUEST = "request";

    protected final GitLabCaller caller;

    /**
     * Creates the API over {@code caller}.
     *
     * @param caller the caller that sends this API's calls
     * @throws NullPointerException if {@code caller} is {@code null}
     */
    protected GitLabResourceApi(final GitLabCaller caller) {
        super(caller);
        this.caller = caller;
    }

    /**
     * Requests the first page of a list that GitLab pages by number.
     *
     * @param path template of the path of the list
     * @param query the query parameters of every page
     * @param request the page to start at
     * @param type the type of the JSON array of items that each page returns
     * @param values the values of the path template, each encoded as one path segment
     * @return the first page; the others are requested when they are asked for
     * @param <T> type of an item
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the request names a page size above 100
     * @throws IOException if the request fails
     */
    protected final <T> GitLabPage<T> list(
            final PathTemplate path,
            final Map<String, String> query,
            final GitLabPageRequest request,
            final JsonType<List<T>> type,
            final Object... values)
            throws IOException {
        return list(path, query, request, GitLabListSpec.pages(type), values);
    }

    /**
     * Requests the first page of a list with the kinds of page request that {@code spec} allows, such as a keyset
     * request on an endpoint that GitLab documents as keyset capable.
     *
     * @param path template of the path of the list
     * @param query the query parameters of every page; it must not hold a parameter that the page request sets
     * @param request the page to start at
     * @param spec what the list accepts and returns
     * @param values the values of the path template, each encoded as one path segment
     * @return the first page; the others are requested when they are asked for
     * @param <T> type of an item
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the list does not accept this kind of request, or the request names a page
     *     size above 100
     * @throws IOException if the request fails
     */
    protected final <T> GitLabPage<T> list(
            final PathTemplate path,
            final Map<String, String> query,
            final GitLabPageRequest request,
            final GitLabListSpec<T> spec,
            final Object... values)
            throws IOException {
        requireNonNull(path, "path");
        requireNonNull(request, PARAM_REQUEST);
        requireNonNull(spec, "spec");
        return caller.list(get(path, values).withQuery(query), request, spec);
    }

    /**
     * Requests the first page of a list with headers of its own.
     *
     * @param path template of the path of the list
     * @param query the query parameters of every page; it must not hold a parameter that the page request sets
     * @param request the page to start at
     * @param spec what the list accepts and returns
     * @param overlayHeaders headers of every page request
     * @param values the values of the path template, each encoded as one path segment
     * @return the first page; the others are requested when they are asked for
     * @param <T> type of an item
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the list does not accept this kind of request, or the request names a page
     *     size above 100
     * @throws IOException if the request fails
     */
    protected final <T> GitLabPage<T> list(
            final PathTemplate path,
            final Map<String, String> query,
            final GitLabPageRequest request,
            final GitLabListSpec<T> spec,
            final HttpHeaders overlayHeaders,
            final Object... values)
            throws IOException {
        requireNonNull(path, "path");
        requireNonNull(request, PARAM_REQUEST);
        requireNonNull(spec, "spec");
        return caller.list(get(path, values).withQuery(query).withHeaders(overlayHeaders), request, spec);
    }

    /**
     * Requests the first page of a list whose query repeats a parameter.
     *
     * @param path template of the path of the list
     * @param query the query parameters of every page; it must not hold a parameter that the page request sets
     * @param request the page to start at
     * @param spec what the list accepts and returns
     * @param values the values of the path template, each encoded as one path segment
     * @return the first page; the others are requested when they are asked for
     * @param <T> type of an item
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the list does not accept this kind of request, or the request names a page
     *     size above 100
     * @throws IOException if the request fails
     */
    protected final <T> GitLabPage<T> listValues(
            final PathTemplate path,
            final Map<String, List<String>> query,
            final GitLabPageRequest request,
            final GitLabListSpec<T> spec,
            final Object... values)
            throws IOException {
        requireNonNull(path, "path");
        requireNonNull(request, PARAM_REQUEST);
        requireNonNull(spec, "spec");
        return caller.list(get(path, values).withQueryValues(query), request, spec);
    }

    /**
     * Refuses the operation before anything is sent if the client was configured with a lower subscription tier than
     * the operation needs. With no tier configured nothing is refused.
     *
     * @param required the lowest tier that offers the operation
     * @param operation the operation, such as its {@code operationId}, named in the exception
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if {@code operation} is blank
     * @throws GitLabTierException if the configured tier is lower than {@code required}
     */
    protected final void requireTier(final GitLabTier required, final String operation) {
        caller.requireTier(required, operation);
    }
}
