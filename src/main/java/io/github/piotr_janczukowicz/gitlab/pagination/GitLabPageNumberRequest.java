package io.github.piotr_janczukowicz.gitlab.pagination;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireAtLeast;

import org.jspecify.annotations.Nullable;

/**
 * A request for a page by number, GitLab's offset pagination (<a href="https://docs.gitlab.com/api/rest/">REST API</a>,
 * section "Offset-based pagination"). A page number below one, or a page size below one, is refused with an
 * {@link IllegalArgumentException}.
 *
 * @param page the page to start at, counted from one
 * @param pageSize the page size, or {@code null} to use the configured one; GitLab accepts at most 100
 */
public record GitLabPageNumberRequest(int page, @Nullable Integer pageSize) implements GitLabPageRequest {

    public GitLabPageNumberRequest {
        requireAtLeast(page, 1, "page");
        requireAtLeast(pageSize, 1, "pageSize");
    }

    /**
     * Page {@code page} with the configured page size.
     *
     * @param page the page, counted from one
     * @return the request
     * @throws IllegalArgumentException if {@code page} is below one
     */
    public static GitLabPageNumberRequest of(final int page) {
        return new GitLabPageNumberRequest(page, null);
    }

    /**
     * Page {@code page} with pages of {@code perPage} items.
     *
     * @param page the page, counted from one
     * @param perPage the page size; GitLab accepts at most 100
     * @return the request
     * @throws IllegalArgumentException if {@code page} or {@code perPage} is below one
     */
    public static GitLabPageNumberRequest of(final int page, final int perPage) {
        return new GitLabPageNumberRequest(page, perPage);
    }
}
