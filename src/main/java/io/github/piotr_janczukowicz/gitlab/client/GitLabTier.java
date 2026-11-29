package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

public enum GitLabTier {
    FREE,

    PREMIUM,

    ULTIMATE;

    /**
     * Whether this tier offers everything that {@code required} does.
     *
     * @param required the tier an operation needs
     * @return {@code true} if this tier is {@code required} or a higher one
     * @throws NullPointerException if {@code required} is {@code null}
     */
    public boolean includes(final GitLabTier required) {
        return compareTo(requireNonNull(required, "required")) >= 0;
    }
}
