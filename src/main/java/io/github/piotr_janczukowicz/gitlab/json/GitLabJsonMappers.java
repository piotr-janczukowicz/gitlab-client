package io.github.piotr_janczukowicz.gitlab.json;

import io.github.piotr_janczukowicz.json.jackson.JsonMappers;
import tools.jackson.databind.json.JsonMapper;

/** The mapper that reads and writes GitLab JSON: the shared settings plus the GitLab core module. */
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
