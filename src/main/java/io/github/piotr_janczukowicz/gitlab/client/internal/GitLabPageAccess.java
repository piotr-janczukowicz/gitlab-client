package io.github.piotr_janczukowicz.gitlab.client.internal;

import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPage;
import io.github.piotr_janczukowicz.pagination.PageWalk;
import io.github.piotr_janczukowicz.pagination.internal.PageFactoryHolder;
import java.lang.invoke.MethodHandles;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Builds a {@link GitLabPage} for the list walk of the client, which lives in another package than the page. Only the
 * client builds pages; the constructor of a page is not part of the supported API.
 */
public final class GitLabPageAccess {

    private static final PageFactoryHolder<Factory> FACTORY = new PageFactoryHolder<>(GitLabPageAccess::initializePage);

    private GitLabPageAccess() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * Registers the factory; called once by {@link GitLabPage}.
     *
     * @param factory builds a page
     * @throws NullPointerException if {@code factory} is {@code null}
     */
    public static void register(final Factory factory) {
        FACTORY.register(factory);
    }

    /**
     * Builds a page.
     *
     * @param items the items of the page; copied
     * @param walk how to reach the next page
     * @param pageCount the number of the page in its walk, counted from one
     * @param totalCount the total number of items that GitLab reports, or {@code null} if it does not
     * @return the page
     * @param <T> type of an item
     * @throws NullPointerException if {@code items} or {@code walk} is {@code null}
     * @throws IllegalArgumentException if {@code pageCount} is below one
     * @throws IllegalStateException if initializing {@link GitLabPage} registers no factory
     */
    public static <T> GitLabPage<T> list(
            final List<T> items,
            final PageWalk<GitLabPage<T>> walk,
            final int pageCount,
            final @Nullable Integer totalCount) {
        return FACTORY.get().list(items, walk, pageCount, totalCount);
    }

    static void initialize(final Class<?> type) {
        try {
            MethodHandles.lookup().ensureInitialized(type);
        } catch (final IllegalAccessException denied) {
            throw new IllegalStateException("Cannot initialize " + type.getName(), denied);
        }
    }

    static void initializePage() {
        initialize(GitLabPage.class);
    }

    /** Builds a page. */
    @FunctionalInterface
    public interface Factory {

        /**
         * Builds a page.
         *
         * @param items the items of the page
         * @param walk how to reach the next page
         * @param pageCount the number of the page in its walk
         * @param totalCount the total number of items, or {@code null} if unknown
         * @param <T> type of an item
         * @return the page
         */
        <T> GitLabPage<T> list(
                List<T> items, PageWalk<GitLabPage<T>> walk, int pageCount, @Nullable Integer totalCount);
    }
}
