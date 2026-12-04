package io.github.piotr_janczukowicz.gitlab.client.pagination;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabKeysetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabNoneRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabOffsetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPage;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequestKind;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.HttpClientExecutor;
import io.github.piotr_janczukowicz.json.JsonCodec;
import io.github.piotr_janczukowicz.json.JsonType;
import io.github.piotr_janczukowicz.pagination.PageWalk;
import io.github.piotr_janczukowicz.pagination.PaginationConfiguration;
import io.github.piotr_janczukowicz.pagination.internal.ListShape;
import io.github.piotr_janczukowicz.pagination.internal.ListWalks;
import io.github.piotr_janczukowicz.pagination.internal.NextPage;
import io.github.piotr_janczukowicz.pagination.internal.NextPages;
import io.github.piotr_janczukowicz.pagination.internal.PageBody;
import io.github.piotr_janczukowicz.pagination.internal.PageDecoder;
import io.github.piotr_janczukowicz.pagination.internal.PageDecoders;
import io.github.piotr_janczukowicz.pagination.internal.PageQuery;
import io.github.piotr_janczukowicz.pagination.internal.PageTarget;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * What one list endpoint accepts and returns: the kinds of page request it supports, whether and up to which size it
 * takes a page size, and the type of the JSON array that it returns. A request of another kind is refused before
 * anything is sent, because GitLab supports some kinds only on selected endpoints.
 *
 * <p>The walk follows the {@code Link} header with {@code rel="next"} of each response and never builds a URL of its
 * own while that header is there, as GitLab asks. A response with a {@code Link} header and no {@code rel="next"} is
 * the last page, even if {@code X-Next-Page} says otherwise. Only a response with no {@code Link} header at all falls
 * back to {@code X-Next-Page}, which names the page number to request: GitLab.com may leave pagination headers out. A
 * response with neither is the last page. A keyset walk never falls back: a response with no {@code Link} header is its
 * last page, because the cursor of the next page exists only in the link.
 *
 * <p>A 204 No Content answer is an empty page; its headers are read like those of any other page. Every page is
 * requested with the headers of the first one, so a list read with {@code Sudo} is read as that user throughout.
 *
 * @param <T> type of an item
 */
public final class GitLabListSpec<T> {

    private final ListShape<GitLabPageRequestKind, T, Void> shape;

    private GitLabListSpec(final ListShape<GitLabPageRequestKind, T, Void> shape) {
        this.shape = shape;
    }

    /**
     * A list that GitLab pages by number: it accepts a request for a page and a request without parameters.
     *
     * @param type the type of the JSON array of items
     * @return the spec
     * @param <T> type of an item
     * @throws NullPointerException if {@code type} is {@code null}
     */
    public static <T> GitLabListSpec<T> offset(final JsonType<List<T>> type) {
        return array(Set.of(GitLabPageRequestKind.OFFSET), type);
    }

    /**
     * A list that GitLab pages by number or by keyset: it accepts a request for a page, a keyset request and a request
     * without parameters. GitLab supports keyset only on selected endpoints and orderings, so a list offers it only
     * where its documentation says so.
     *
     * @param type the type of the JSON array of items
     * @return the spec
     * @param <T> type of an item
     * @throws NullPointerException if {@code type} is {@code null}
     */
    public static <T> GitLabListSpec<T> offsetAndKeyset(final JsonType<List<T>> type) {
        return array(Set.of(GitLabPageRequestKind.OFFSET, GitLabPageRequestKind.KEYSET), type);
    }

    /**
     * A list whose body is a JSON array, for the kinds of request in {@code allowedKinds}. The total of a page is the
     * {@code X-Total} header, when GitLab sends it.
     *
     * @param allowedKinds the kinds of request the list accepts besides one without parameters
     * @param type the type of the JSON array of items
     * @return the spec
     * @param <T> type of an item
     * @throws NullPointerException if {@code allowedKinds} or {@code type} is {@code null}
     */
    public static <T> GitLabListSpec<T> array(
            final Set<GitLabPageRequestKind> allowedKinds, final JsonType<List<T>> type) {
        return of(allowedKinds, PageDecoders.array(type, GitLabHeaders.TOTAL));
    }

    /**
     * A list whose body is a JSON object that holds the items as one array, for the kinds of request in
     * {@code allowedKinds}. A page reports no total.
     *
     * @param allowedKinds the kinds of request the list accepts besides one without parameters
     * @param wrapperType the type of the JSON object
     * @param items takes the array out of the object; {@code null} stands for an empty list
     * @return the spec
     * @param <T> type of an item
     * @param <W> type of the object
     * @throws NullPointerException if an argument is {@code null}
     */
    public static <T, W> GitLabListSpec<T> wrapped(
            final Set<GitLabPageRequestKind> allowedKinds,
            final JsonType<W> wrapperType,
            final Function<W, @Nullable List<T>> items) {
        return of(allowedKinds, PageDecoders.wrapped(wrapperType, items, null));
    }

    /**
     * Copy that never sends a page size and refuses a request that names one.
     *
     * @return the spec
     */
    public GitLabListSpec<T> withoutPerPage() {
        return new GitLabListSpec<>(shape.withoutPerPage());
    }

    /**
     * Copy with a lower limit of the page size, for an endpoint that documents one.
     *
     * @param maxPerPage the largest page size the endpoint accepts
     * @return the spec
     * @throws IllegalArgumentException if {@code maxPerPage} is outside
     *     {@code 1..}{@value PaginationConfiguration#MAX_PER_PAGE}
     */
    public GitLabListSpec<T> withMaxPerPage(final int maxPerPage) {
        return new GitLabListSpec<>(shape.withMaxPerPage(maxPerPage));
    }

    /**
     * The kinds of request the endpoint accepts besides {@link GitLabPageRequestKind#NONE}, which every list accepts.
     *
     * @return the kinds; the set cannot be changed
     */
    public Set<GitLabPageRequestKind> allowedKinds() {
        return shape.allowedKinds();
    }

    /**
     * Checks that the endpoint accepts a request.
     *
     * @param request the request
     * @throws NullPointerException if {@code request} is {@code null}
     * @throws IllegalArgumentException if the endpoint does not accept this kind of request, or the request names a
     *     page size and the endpoint takes none
     */
    public void requireSupported(final GitLabPageRequest request) {
        shape.requireSupported(
                GitLabPageRequestKind.of(requireNonNull(request, "request")),
                request.perPage().isPresent());
    }

    /**
     * Requests the first page of a list; the others are requested as they are asked for.
     *
     * @param executor sends the requests, with the credentials of the client
     * @param codec reads the body of each page
     * @param pagination the page size and the limit of pages
     * @param call the {@code GET} of the list, without a body; its query and headers apply to every page
     * @param request the page to start at
     * @return the first page
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if {@code call} has no API path (checked first), is not a {@code GET} or has a
     *     body; otherwise if the list does not accept this kind of request, the request names a page size above the
     *     maximum of the list, or the query already holds a parameter that the request sets
     * @throws IOException if a request fails
     */
    public GitLabPage<T> firstPage(
            final HttpClientExecutor executor,
            final JsonCodec codec,
            final PaginationConfiguration pagination,
            final HttpCall call,
            final GitLabPageRequest request)
            throws IOException {
        requireNonNull(executor, "executor");
        requireNonNull(codec, "codec");
        requireNonNull(pagination, "pagination");
        final PageTarget target = PageTarget.of(call);
        requireSupported(request);
        return ListWalks.start(executor, codec, pagination, target, queryOf(request), shape, next(request), this::page);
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
     *     size above 100, or the query already holds a parameter that the request sets
     */
    public static HttpCall pageParameters(
            final HttpCall call,
            final GitLabPageRequest request,
            final Set<GitLabPageRequestKind> kinds,
            final PaginationConfiguration pagination) {
        ListShape.requireKind(
                GitLabPageRequestKind.of(requireNonNull(request, "request")), GitLabPageRequestKind.NONE, kinds);
        return ListWalks.withPageParameters(call, queryOf(request), pagination);
    }

    private static <T> NextPage<PageBody<T, Void>> next(final GitLabPageRequest request) {
        if (request instanceof GitLabKeysetRequest) {
            return NextPages.link();
        }
        return NextPages.linkThenHeader(GitLabHeaders.NEXT_PAGE, GitLabOffsetRequest.PAGE_PARAM);
    }

    private GitLabPage<T> page(final PageBody<T, Void> body, final PageWalk<GitLabPage<T>> walk, final int pageCount) {
        return new GitLabPage<>(body.items(), walk, pageCount, body.totalCount());
    }

    private static PageQuery queryOf(final GitLabPageRequest request) {
        final Map<String, String> parameters = new LinkedHashMap<>();
        request.addQuery(parameters);
        return PageQuery.of(parameters, request.perPage(), request instanceof GitLabNoneRequest);
    }

    private static <T> GitLabListSpec<T> of(
            final Set<GitLabPageRequestKind> allowedKinds, final PageDecoder<T, Void> decoder) {
        return new GitLabListSpec<>(
                ListShape.of(GitLabPageRequestKind.NONE, allowedKinds, decoder, PaginationConfiguration.MAX_PER_PAGE));
    }
}
