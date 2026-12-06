package io.github.piotr_janczukowicz.gitlab.json;

import io.github.piotr_janczukowicz.json.JsonCodec;
import io.github.piotr_janczukowicz.json.jackson.JacksonJsonCodec;

/** The JSON codec of the GitLab client. */
public final class GitLabJsonCodecs {

    private static final JsonCodec DEFAULTS = new JacksonJsonCodec(GitLabJsonMappers.defaults());

    private GitLabJsonCodecs() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * The shared codec of the GitLab client: the
     * {@link io.github.piotr_janczukowicz.json.jackson.JsonMappers#snakeCase() snake_case mapper} of the common core,
     * with the reader of GitLab's error body added.
     *
     * @return the shared, thread-safe codec; the same instance on every call
     */
    public static JsonCodec defaults() {
        return DEFAULTS;
    }
}
