package io.github.piotr_janczukowicz.gitlab.pagination;

import java.util.Map;
import java.util.OptionalInt;

/**
 * Which page of a list to start at, and how big the pages are. Create one with {@link #byPage()}, {@link #none()} or
 * the factories of {@link GitLabPageNumberRequest} and {@link GitLabKeysetRequest}. The walk then follows the links
 * that GitLab sends, so a request only names the first page.
 */
public sealed interface GitLabPageRequest permits GitLabNoneRequest, GitLabPageNumberRequest, GitLabKeysetRequest {

    /**
     * The page size that this request asks for.
     *
     * @return the size, or empty to use the configured page size
     */
    OptionalInt perPage();

    /**
     * Adds the parameters that select the first page.
     *
     * @param query receives the parameters; an existing entry of the same name is replaced
     */
    void addQuery(Map<String, String> query);

    /**
     * The first page, with the configured page size.
     *
     * @return the request
     */
    static GitLabPageRequest byPage() {
        return GitLabPageNumberRequest.of(1);
    }

    /**
     * No pagination parameter at all: the server's default page size and first page. The configured page size is not
     * sent either, so a client set up for 100 items per page still gets the server's default; the query may carry its
     * own {@code per_page} or {@code page}.
     *
     * @return the request
     */
    static GitLabPageRequest none() {
        return new GitLabNoneRequest();
    }
}
