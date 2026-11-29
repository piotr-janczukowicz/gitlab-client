package io.github.piotr_janczukowicz.gitlab.json;

import io.github.piotr_janczukowicz.json.jackson.JsonMappers;
import tools.jackson.databind.json.JsonMapper;

final class GitLabJsonMappers {

    private static final JsonMapper DEFAULTS =
            JsonMappers.snakeCase().addModule(GitLabCoreModule.create()).build();

    private GitLabJsonMappers() {
        throw new UnsupportedOperationException("Utility class");
    }

    static JsonMapper defaults() {
        return DEFAULTS;
    }
}
