package io.github.piotr_janczukowicz.gitlab.client.internal;

import io.github.piotr_janczukowicz.gitlab.client.GitLabFlavor;
import io.github.piotr_janczukowicz.http.client.internal.HttpOriginGuard;
import io.github.piotr_janczukowicz.http.uri.HttpUris;
import java.net.URI;
import java.util.Set;

/**
 * Where the APIs of a GitLab instance live: the REST API at the instance root plus {@code api/v4}, and the GraphQL
 * endpoint at the instance root plus {@code api/graphql}. The root keeps its sub-path, so an instance served under a
 * relative URL root such as {@code https://example.com/gitlab} has its API at
 * {@code https://example.com/gitlab/api/v4/}.
 *
 * <p>The API path {@code /api/v4} is documented (<a href="https://docs.gitlab.com/api/rest/">REST API</a>, section
 * "Make a REST API request"). GitLab documents the relative URL root of an installation, but nowhere the API URL under
 * it, so joining the two is not a documented form. It is how the other clients do it: python-gitlab, GitLab's official
 * Go client and gitlab4j-api each keep the sub-path of the URL they are given and append {@code /api/v4} to it. It has
 * not been tried against a live instance that runs under a relative URL root. Of those clients, only the Go client also
 * accepts a root that already ends in {@code /api/v4} without repeating it, as this class does.
 *
 * <p>{@link #of(URI)} refuses a root that is not an absolute {@code http} or {@code https} URI with a host that Java
 * can parse (a name with an underscore is not one), or that carries user info, a query or a fragment, with an
 * {@link IllegalArgumentException} that names the URI without them; {@code null} is a {@link NullPointerException}.
 */
// S1075: these paths are fixed parts of GitLab's API, not deployment settings; an instance
// cannot serve them anywhere else, so a configurable parameter would only allow wrong values.
@SuppressWarnings("java:S1075")
public final class GitLabApiBase {

    private static final String GITLAB_API_HOST = "gitlab.com";
    private static final String API_ROOT = "/api/v4";
    private static final String GRAPHQL_PATH = "/api/graphql";

    private final URI uri;

    private GitLabApiBase(final URI uri) {
        HttpUris.withTrailingSlash(uri, "instanceRoot");
        if (uri.getHost() == null) {
            throw new IllegalArgumentException("instanceRoot must have a host that Java can parse, which a name with an"
                    + " underscore does not have: " + HttpUris.describeSafe(uri));
        }
        this.uri = uri;
    }

    /**
     * Creates the base of an instance.
     *
     * @param uri root URI of the instance
     * @return the base
     * @throws NullPointerException if {@code uri} is {@code null}
     * @throws IllegalArgumentException if {@code uri} is not an acceptable root, see {@link GitLabApiBase}
     */
    public static GitLabApiBase of(final URI uri) {
        return new GitLabApiBase(uri);
    }

    /**
     * The URI of the GraphQL endpoint, a sibling of the REST API below the same instance root.
     *
     * @return the instance root, its sub-path kept, followed by {@code /api/graphql}, with no trailing slash; the same
     *     URI whether or not the root already ended in {@code /api/v4}
     */
    public URI graphqlUri() {
        final String path = withoutTrailingSlashes(uri.getRawPath());
        final String root = path.endsWith(API_ROOT) ? path.substring(0, path.length() - API_ROOT.length()) : path;
        return URI.create(uri.getScheme() + "://" + uri.getRawAuthority() + root + GRAPHQL_PATH);
    }

    /**
     * The flavor that the instance root implies. Only the host {@code gitlab.com}, compared without regard to case, is
     * {@link GitLabFlavor#GITLAB_COM}; any other host is {@link GitLabFlavor#SELF_MANAGED}.
     * {@link GitLabFlavor#DEDICATED} is never inferred, because GitLab documents no host name pattern for it and
     * Dedicated instances can use a custom domain (<a href="https://docs.gitlab.com/administration/dedicated/">GitLab
     * Dedicated</a>).
     *
     * @return the implied flavor
     */
    public GitLabFlavor impliedFlavor() {
        return GITLAB_API_HOST.equalsIgnoreCase(uri.getHost()) ? GitLabFlavor.GITLAB_COM : GitLabFlavor.SELF_MANAGED;
    }

    /**
     * The URI that request paths are resolved against.
     *
     * @return the instance root, its sub-path kept, followed by {@code /api/v4/}; the same URI whether or not the root
     *     already ended in {@code /api/v4}
     */
    URI apiUri() {
        final String path = withoutTrailingSlashes(uri.getRawPath());
        final String apiPath = path.endsWith(API_ROOT) ? path : path + API_ROOT;
        return URI.create(uri.getScheme() + "://" + uri.getRawAuthority() + apiPath + "/");
    }

    /**
     * The origin guard of a client of this instance: it accepts what {@link HttpOriginGuard} accepts under
     * {@link #apiUri()}, and additionally a {@code POST} to {@link #graphqlUri()}, which lies outside that path.
     *
     * @return the guard
     */
    HttpOriginGuard originGuard() {
        return new HttpOriginGuard(apiUri(), Set.of(graphqlUri()));
    }

    private static String withoutTrailingSlashes(final String path) {
        int end = path.length();
        while (end > 0 && path.charAt(end - 1) == '/') {
            end--;
        }
        return path.substring(0, end);
    }
}
