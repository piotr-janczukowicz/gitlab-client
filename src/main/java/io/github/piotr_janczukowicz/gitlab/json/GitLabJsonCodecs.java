package io.github.piotr_janczukowicz.gitlab.json;

import io.github.piotr_janczukowicz.json.JsonCodec;
import io.github.piotr_janczukowicz.json.jackson.JacksonJsonCodec;

public final class GitLabJsonCodecs {

    private static final JsonCodec DEFAULTS = new JacksonJsonCodec(GitLabJsonMappers.defaults());

    private GitLabJsonCodecs() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * The codec that the client packages use. It reads {@code snake_case} names as record components, ignores
     * properties a type does not have, reads every timestamp shape that GitLab sends, and decodes collections as
     * immutable ones.
     *
     * <p>A record component of a primitive type fails the decode when its property is missing or {@code null}; a
     * missing property of any other type reads as {@code null}. An enum constant that the library does not know reads
     * as {@code null}.
     *
     * @return the shared, thread-safe codec; the same instance on every call
     */
    public static JsonCodec defaults() {
        return DEFAULTS;
    }
}
