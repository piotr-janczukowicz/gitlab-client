package io.github.piotr_janczukowicz.gitlab.client.internal;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.http.HttpHeaderNames;
import java.util.Set;

/**
 * The headers in which GitLab accepts credentials. Exported only to the modules that build clients; it is not part of
 * the API.
 */
public final class GitLabCredentialHeaders {

    /** {@code Authorization}, {@code PRIVATE-TOKEN} and {@code JOB-TOKEN}. */
    public static final Set<String> NAMES =
            Set.of(HttpHeaderNames.AUTHORIZATION, GitLabHeaders.PRIVATE_TOKEN, GitLabHeaders.JOB_TOKEN);

    private GitLabCredentialHeaders() {
        throw new UnsupportedOperationException("Utility class");
    }
}
