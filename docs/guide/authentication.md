# Authentication in depth

Previous: [Configuration](configuration.md) · Next: [Rate limiting in depth](rate-limiting.md) · [Guide index](README.md)

`GitLabAuthenticationProviders` creates a provider for each token type that GitLab documents for its REST API
([Authentication](https://docs.gitlab.com/api/rest/authentication/)).

| Factory | Token | Sent as |
|---|---|---|
| `personalToken(token)` | Personal, project or group access token | `Authorization: Bearer` |
| `oauth(token)` | OAuth 2.0 access token | `Authorization: Bearer` |
| `jobToken(token)` | `CI_JOB_TOKEN` of a CI/CD job | `JOB-TOKEN` header, no `Authorization` header |

A bearer token that you replace over time comes from `AuthenticationProviders.bearer(identity, supplier)` of the common
core, see below. A job token reaches only the REST endpoints that the project allows, and not the GraphQL endpoint:
GitLab states "You cannot use job tokens to authenticate GraphQL requests." (see [CI/CD job
token](https://docs.gitlab.com/ci/jobs/ci_job_token/)), so `GitLabCaller.graphql()` throws an `IllegalStateException`
for a client that has one. Deploy tokens cannot be used with the GitLab API, and GitLab refuses a token sent two ways
with a 400, so there is no factory for either.

## Personal access tokens

`GitLabAuthenticationProviders.personalToken(token)` sends `Bearer <token>`. It takes a personal, a project or a group
access token. Give a token only the scopes the calls need, such as `read_api` for reads, and an expiry date.

```java
GitLabClient client = GitLabClients.create(
        GitLabAuthenticationProviders.personalToken(System.getenv("GITLAB_TOKEN")), "my-app/1.0");
```

## Rotating tokens

An OAuth access token lasts two hours, and an access token can be rotated. `AuthenticationProviders.bearer(identity,
tokens)` asks `tokens` for the current token on each request.

```java
AuthenticationProvider provider = AuthenticationProviders.bearer("ci-bot", refresher::currentToken);
```

- The identity names the principal, such as a service account. The rate-limit state and the response cache are kept per
  identity, so they survive each replacement. It must be unique per principal, appears in logs and is never a secret.
- A 401 is not retried; a new token is picked up by the next request. To renew a token and resend the request once
  after a 401, use `AuthenticationProviders.bearer(tokens, canRenew)` of the common core.
- An exception that the supplier throws reaches the caller of that request unchanged. A blank token is an
  `IllegalArgumentException`, a `null` token a `NullPointerException`.

## Unauthenticated access

`AuthenticationProviders.none()` sends no `Authorization` header. Use it only for public data: GitLab hides most
endpoints from unauthenticated callers and limits them per IP address. See [Rate limiting](rate-limiting.md) for how
the client counts them.

```java
GitLabClient client = GitLabClients.create(AuthenticationProviders.none(), "my-app/1.0");
```

## Errors

- `GitLabUnauthorizedException` (401): the token is missing, expired, revoked or malformed.
- `GitLabForbiddenException` (403): the token lacks the scope or the permission the request needs, or the access is
  blocked. A 403 is never a rate limit.
- `GitLabNotFoundException` (404): for a private resource GitLab may answer 404 instead of 403.

```java
try {
    return caller.fetch(HttpCall.get("/user"), Me.class);
} catch (GitLabUnauthorizedException e) {
    throw new IllegalStateException("Token expired or revoked, re-authenticate", e);
}
```

## Security

- A token is sent in a header, never in the query string.
- A token does not show in `toString` of a provider, and secrets in response headers are hidden when an exception is
  printed.
- Keep tokens out of source code and logs; the identity of a rotating provider is logged.
