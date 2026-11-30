package io.github.piotr_janczukowicz.gitlab.pagination;

import io.github.piotr_janczukowicz.gitlab.client.internal.GitLabPageAccess;
import io.github.piotr_janczukowicz.pagination.AbstractPage;
import io.github.piotr_janczukowicz.pagination.PageWalk;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One page of a list that GitLab hands out in pages, and the way to the next one. The next page is requested when it is
 * asked for, never earlier, so {@code stream().limit(n)} stops further requests.
 *
 * <p>The walk follows the {@code Link} header of each response, as GitLab asks, and falls back to {@code X-Next-Page}
 * only when a response has no {@code Link} header at all. A response with neither ends the walk. A keyset walk never
 * falls back to {@code X-Next-Page}: the cursor of the next page exists only in the link. The page limit of the client
 * configuration ends the walk with an exception instead of stopping silently.
 *
 * <p>Pagination by page number has a limit on how deep it goes: 50,000 records by default, on endpoints that also offer
 * keyset pagination (<a href="https://docs.gitlab.com/administration/instance_limits/">instance limits</a>). A walk
 * past it fails partway with GitLab's own error, and keyset pagination is the way past it.
 *
 * <p>A page is not thread-safe to advance, and it can only advance while it is the latest page of its walk.
 *
 * @param <T> type of an item
 */
public final class GitLabPage<T> extends AbstractPage<T, GitLabPage<T>> {

    static {
        GitLabPageAccess.register(GitLabPage::new);
    }

    /**
     * Describes a page.
     *
     * @param items the items of this page; copied
     * @param walk how to reach the next page
     * @param pageCount the number of this page in its walk, counted from one
     * @param totalCount the total number of items that GitLab reports, or {@code null} if it does not
     * @throws NullPointerException if {@code items} or {@code walk} is {@code null}
     * @throws IllegalArgumentException if {@code pageCount} is below one
     */
    GitLabPage(
            final List<T> items,
            final PageWalk<GitLabPage<T>> walk,
            final int pageCount,
            final @Nullable Integer totalCount) {
        super(items, totalCount, walk, pageCount);
    }

    @Override
    protected GitLabPage<T> self() {
        return this;
    }
}
