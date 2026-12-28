package io.github.piotr_janczukowicz.test;

import io.github.piotr_janczukowicz.gitlab.client.GitLabCaller;
import io.github.piotr_janczukowicz.gitlab.client.GitLabClient;
import io.github.piotr_janczukowicz.gitlab.client.GitLabClientConfiguration;
import io.github.piotr_janczukowicz.gitlab.client.TestGitLabClients;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProvider;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import java.net.URI;

public final class TestClients {

    public static final URI GITLAB_BASE = TestHosts.GITLAB;

    public static final String TOKEN = "gl-token";

    public static final String USER_AGENT = "test-agent/1.0";

    private TestClients() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static String perPageQuery() {
        return "per_page=" + 100;
    }

    public static AuthenticationProvider auth() {
        return AuthenticationProviders.bearer(TOKEN);
    }

    public static GitLabClientConfiguration.Builder configurationBuilder(final URI baseUri) {
        return GitLabClientConfiguration.builder().settings(s -> s.baseUri(baseUri));
    }

    public static GitLabClientConfiguration configuration(final URI baseUri) {
        return configurationBuilder(baseUri).build();
    }

    public static GitLabClient client(final HttpTransport transport) {
        return client(GITLAB_BASE, transport);
    }

    public static GitLabClient client(final URI baseUri, final HttpTransport transport) {
        return TestGitLabClients.raw(transport, configuration(baseUri));
    }

    public static GitLabCaller caller(final GitLabClient client) {
        return GitLabCaller.of(client);
    }

    public static GitLabCaller caller(final HttpTransport transport) {
        return caller(GITLAB_BASE, transport);
    }

    public static GitLabCaller caller(final URI baseUri, final HttpTransport transport) {
        return GitLabCaller.of(client(baseUri, transport));
    }
}
