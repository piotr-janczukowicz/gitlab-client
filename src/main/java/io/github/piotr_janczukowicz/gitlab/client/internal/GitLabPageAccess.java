package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPage;
import io.github.piotr_janczukowicz.pagination.PageWalk;
import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;

/**
 * Builds a {@link GitLabPage} for the list walk of the client, which lives in another package than the page. Only the
 * client builds pages; the constructor of a page is not part of the supported API.
 */
public final class GitLabPageAccess {

    private static final AtomicReference<@Nullable Factory> FACTORY = new AtomicReference<>();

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
        FACTORY.set(requireNonNull(factory, "factory"));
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
     */
    public static <T> GitLabPage<T> list(
            final List<T> items,
            final PageWalk<GitLabPage<T>> walk,
            final int pageCount,
            final @Nullable Integer totalCount) {
        return factory().list(items, walk, pageCount, totalCount);
    }

    static void initialize(final Class<?> type) {
        try {
            MethodHandles.lookup().ensureInitialized(type);
        } catch (final IllegalAccessException denied) {
            throw new IllegalStateException("Cannot initialize " + type.getName(), denied);
        }
    }

    private static Factory factory() {
        if (FACTORY.get() == null) {
            initialize(GitLabPage.class);
        }
        return requireNonNull(FACTORY.get(), "factory");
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
