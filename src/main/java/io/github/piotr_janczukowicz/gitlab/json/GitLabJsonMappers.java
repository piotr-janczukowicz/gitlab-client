package io.github.piotr_janczukowicz.gitlab.json;

import io.github.piotr_janczukowicz.gitlab.client.internal.GitLabErrorBody;
import io.github.piotr_janczukowicz.json.jackson.JsonMappers;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

final class GitLabJsonMappers {

    private static final JsonMapper DEFAULTS = JsonMappers.snakeCase()
            .addModule(new SimpleModule("GitLabCore")
                    .addDeserializer(GitLabErrorBody.class, new GitLabErrorBodyDeserializer()))
            .build();

    private GitLabJsonMappers() {
        throw new UnsupportedOperationException("Utility class");
    }

    static JsonMapper defaults() {
        return DEFAULTS;
    }
}
