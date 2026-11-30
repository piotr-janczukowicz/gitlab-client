package io.github.piotr_janczukowicz.gitlab.client.internal;

import static io.github.piotr_janczukowicz.util.ValidationUtils.requireNonNull;

import io.github.piotr_janczukowicz.http.HttpMethod;
import io.github.piotr_janczukowicz.http.client.HttpOriginGuard;
import io.github.piotr_janczukowicz.http.uri.ParsedUrl;
import java.net.URI;
import org.jspecify.annotations.Nullable;

/**
 * The origin guard of a GitLab client: it accepts what the base guard accepts under {@code /api/v4}, and additionally a
 * {@code POST} to the GraphQL endpoint of the same instance, which lies outside that path.
 */
final class GitLabOriginGuard extends HttpOriginGuard {

    private final ParsedUrl graphql;

    GitLabOriginGuard(final GitLabApiBase apiBase) {
        super(requireNonNull(apiBase, "apiBase").apiUri());
        this.graphql = ParsedUrl.of(apiBase.graphqlUri());
    }

    @Override
    public ParsedUrl requireTarget(final HttpMethod method, final URI uri, final @Nullable ParsedUrl parsed) {
        requireNonNull(method, "method");
        requireNonNull(uri, "uri");
        if (parsed != null && !hasDotSegments(uri) && isGraphql(method, parsed)) {
            return parsed;
        }
        return super.requireTarget(method, uri, parsed);
    }

    @Override
    public ParsedUrl requireTarget(final HttpMethod method, final ParsedUrl url) {
        requireNonNull(method, "method");
        requireNonNull(url, "url");
        if (isGraphql(method, url)) {
            return url;
        }
        return super.requireTarget(method, url);
    }

    private boolean isGraphql(final HttpMethod method, final ParsedUrl url) {
        return method == HttpMethod.POST
                && !isOffOrigin(url)
                && graphql.encodedPath().equals(url.encodedPath());
    }
}
