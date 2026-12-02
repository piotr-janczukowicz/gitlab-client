package io.github.piotr_janczukowicz.gitlab.client.pagination;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.pagination.GitLabNoneRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.pagination.PageQueries;
import io.github.piotr_janczukowicz.pagination.PaginationConfiguration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

final class GitLabPageQueries {

    private static final String PER_PAGE = "per_page";

    private GitLabPageQueries() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * The page size to send: the one the request names, or the configured one, never more than {@code maxPerPage}.
     *
     * @throws IllegalArgumentException if the request names a size above {@code maxPerPage}
     */
    static int boundPerPage(
            final GitLabPageRequest request, final PaginationConfiguration configuration, final int maxPerPage) {
        requireNonNull(request, "request");
        requireNonNull(configuration, "configuration");
        final OptionalInt explicit = request.perPage();
        return PageQueries.boundPerPage(explicit.isPresent() ? explicit.getAsInt() : null, configuration, maxPerPage);
    }

    /**
     * The base query, then the page parameters of the request, then the page size if it is sent and the request is not
     * one without parameters.
     *
     * @throws IllegalArgumentException if the base query already holds a parameter that the request adds
     */
    static Map<String, List<String>> queryValues(
            final GitLabPageRequest request,
            final Map<String, List<String>> baseQuery,
            final int perPage,
            final boolean isPerPageSent) {
        requireNonNull(request, "request");
        requireNonNull(baseQuery, "baseQuery");
        final Map<String, String> parameters = new LinkedHashMap<>();
        request.addQuery(parameters);
        if (isPerPageSent && !(request instanceof GitLabNoneRequest)) {
            parameters.put(PER_PAGE, String.valueOf(perPage));
        }
        return PageQueries.withParameters(baseQuery, parameters);
    }
}
