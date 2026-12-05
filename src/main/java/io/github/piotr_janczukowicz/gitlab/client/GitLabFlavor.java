package io.github.piotr_janczukowicz.gitlab.client;

/**
 * The GitLab offering a client talks to. It sets defaults only: no operation is guarded by it, because the OpenAPI
 * description does not mark operations that only one offering has.
 */
public enum GitLabFlavor {
    GITLAB_COM,

    DEDICATED,

    SELF_MANAGED;
}
