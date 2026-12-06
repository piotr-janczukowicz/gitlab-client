package io.github.piotr_janczukowicz.gitlab.client;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProvider;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;

/**
 * Credentials for GitLab's token types (<a href="https://docs.gitlab.com/api/rest/authentication/">REST API
 * authentication</a>). Personal, project and group access tokens and OAuth 2.0 tokens are sent as {@code Authorization:
 * Bearer}, which GitLab documents for all of them. A job token is sent as the {@code JOB-TOKEN} header: GitLab
 * documents no other header for it, and it reaches only the endpoints that the project allows, and not the GraphQL
 * endpoint (<a href="https://docs.gitlab.com/ci/jobs/ci_job_token/">CI/CD job token</a>). None of them is ever put in
 * the query string, and none shows its token in {@code toString}.
 *
 * <p>Deploy tokens cannot be used with the GitLab API, and a token sent two ways is refused by GitLab with a 400, so
 * there is no factory for either.
 */
public final class GitLabAuthenticationProviders {

    private GitLabAuthenticationProviders() {
        throw new UnsupportedOperationException("Utility class");
    }

    /**
     * A personal, project or group access token.
     *
     * @param token the token
     * @return provider that always sends {@code Authorization: Bearer <token>}
     * @throws NullPointerException if {@code token} is {@code null}
     * @throws IllegalArgumentException if {@code token} is blank
     */
    public static AuthenticationProvider personalToken(final String token) {
        return AuthenticationProviders.bearer(token);
    }

    /**
     * An OAuth 2.0 access token. OAuth access tokens last two hours, so for a client that outlives one use
     * {@link AuthenticationProviders#bearer(String, java.util.function.Supplier)}.
     *
     * @param token the token
     * @return provider that always sends {@code Authorization: Bearer <token>}
     * @throws NullPointerException if {@code token} is {@code null}
     * @throws IllegalArgumentException if {@code token} is blank
     */
    public static AuthenticationProvider oauth(final String token) {
        return AuthenticationProviders.bearer(token);
    }

    /**
     * The token of a CI/CD job, {@code CI_JOB_TOKEN}.
     *
     * @param token the token
     * @return provider that always sends the {@code JOB-TOKEN} header and no {@code Authorization} header; a client
     *     with it has no {@link GitLabCaller#graphql() GraphQL call}
     * @throws NullPointerException if {@code token} is {@code null}
     * @throws IllegalArgumentException if {@code token} is blank
     */
    public static AuthenticationProvider jobToken(final String token) {
        return AuthenticationProviders.header(GitLabHeaders.JOB_TOKEN, token);
    }
}
