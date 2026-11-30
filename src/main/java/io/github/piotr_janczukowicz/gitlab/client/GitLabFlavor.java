package io.github.piotr_janczukowicz.gitlab.client;

/**
 * The GitLab offering a client talks to. It guards no operation, because the OpenAPI description does not mark
 * operations that only one offering has. Its one effect is that a subscription tier cannot be configured for
 * {@link #GITLAB_COM}; otherwise it is informational, and {@link #DEDICATED} and {@link #SELF_MANAGED} behave alike.
 */
public enum GitLabFlavor {
    /** The multi-tenant service at gitlab.com, whose subscription belongs to a top-level group. */
    GITLAB_COM,

    /** A single-tenant instance that GitLab hosts, often under a custom domain. */
    DEDICATED,

    /** An instance that the user runs. */
    SELF_MANAGED
}
