package io.github.piotr_janczukowicz.gitlab.client.pagination;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireBetween;
import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequestKind;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.client.internal.ListBodies;
import io.github.piotr_janczukowicz.json.JsonCodec;
import io.github.piotr_janczukowicz.json.JsonType;
import io.github.piotr_janczukowicz.pagination.PaginationConfiguration;
import io.github.piotr_janczukowicz.util.SetUtils;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * What one list endpoint accepts and returns: the kinds of page request it supports, whether and up to which size it
 * takes a page size, and the type of the JSON array that it returns. A request of another kind is refused before
 * anything is sent, because GitLab supports some kinds only on selected endpoints.
 *
 * @param <T> type of an item
 */
public final class GitLabListSpec<T> {

    private final Set<GitLabPageRequestKind> allowedKinds;
    private final Decoder<T> decoder;
    private final boolean isPerPageSent;
    private final int maxPerPage;

    private GitLabListSpec(
            final Set<GitLabPageRequestKind> allowedKinds,
            final Decoder<T> decoder,
            final boolean isPerPageSent,
            final int maxPerPage) {
        this.allowedKinds = allowedKinds;
        this.decoder = decoder;
        this.isPerPageSent = isPerPageSent;
        this.maxPerPage = requireBetween(maxPerPage, 1, PaginationConfiguration.MAX_PER_PAGE, "maxPerPage");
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
     * Copy that never sends a page size and refuses a request that names one.
     *
     * @return the spec
     */
    public GitLabListSpec<T> withoutPerPage() {
        return new GitLabListSpec<>(allowedKinds, decoder, false, maxPerPage);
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
        return new GitLabListSpec<>(allowedKinds, decoder, isPerPageSent, maxPerPage);
    }

    /**
     * The kinds of request the endpoint accepts besides {@link GitLabPageRequestKind#NONE}, which every list accepts.
     *
     * @return the kinds; the set cannot be changed
     */
    public Set<GitLabPageRequestKind> allowedKinds() {
        return allowedKinds;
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
        requireSupported(request, allowedKinds);
        if (!isPerPageSent && request.perPage().isPresent()) {
            throw new IllegalArgumentException("unsupported pagination request: this list does not accept a page size");
        }
    }

    static void requireSupported(final GitLabPageRequest request, final Set<GitLabPageRequestKind> allowed) {
        final GitLabPageRequestKind kind = GitLabPageRequestKind.of(requireNonNull(request, "request"));
        final Set<GitLabPageRequestKind> accepted = new TreeSet<>(requireNonNull(allowed, "allowed"));
        accepted.add(GitLabPageRequestKind.NONE);
        if (!accepted.contains(kind)) {
            throw new IllegalArgumentException("unsupported pagination request: this list does not accept a " + kind
                    + " page request; it accepts " + accepted);
        }
    }

    Decoder<T> decoder() {
        return decoder;
    }

    boolean isPerPageSent() {
        return isPerPageSent;
    }

    int maxPerPage() {
        return maxPerPage;
    }

    static <T> GitLabListSpec<T> of(
            final Set<GitLabPageRequestKind> allowedKinds, final Decoder<T> decoder, final int maxPerPage) {
        return new GitLabListSpec<>(
                SetUtils.copyOf(allowedKinds, "allowedKinds"), requireNonNull(decoder, "decoder"), true, maxPerPage);
    }

    private static <T> GitLabListSpec<T> array(
            final Set<GitLabPageRequestKind> allowedKinds, final JsonType<List<T>> type) {
        requireNonNull(type, "type");
        return of(
                allowedKinds,
                (response, json) -> ListBodies.decode(json, response.requireBodyBytes(), type),
                PaginationConfiguration.MAX_PER_PAGE);
    }

    @FunctionalInterface
    interface Decoder<T> {

        List<T> decode(HttpResponse response, JsonCodec json);
    }
}
