package io.github.piotr_janczukowicz.gitlab.json;

import io.github.piotr_janczukowicz.gitlab.client.internal.GitLabErrorBody;
import tools.jackson.databind.module.SimpleModule;

final class GitLabCoreModule {

    private GitLabCoreModule() {
        throw new UnsupportedOperationException("Utility class");
    }

    static SimpleModule create() {
        final SimpleModule module = new SimpleModule("GitLabCore");
        module.addDeserializer(GitLabErrorBody.class, new GitLabErrorBodyDeserializer());
        return module;
    }
}
