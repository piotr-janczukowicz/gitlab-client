# Configuration

Next: [Authentication in depth](authentication.md) · [Guide index](README.md)

`GitLabClientConfiguration.builder()` builds an immutable configuration; `GitLabClientConfiguration.defaults()` targets
gitlab.com. Pass it to `GitLabClients.create(authentication, userAgent, configuration)`.

| Option | What it sets |
|---|---|
| `baseUri` | The instance root; a trailing `/api/v4` is accepted and not repeated. Default `https://gitlab.com`. A sub-path is allowed for a relative URL root (`https://example.com/gitlab`); GitLab does not document that form, it follows what python-gitlab, the Go client and gitlab4j-api do |
| `defaultHeaders` | Headers sent with every request, such as `Sudo`; never `User-Agent`, which is an argument of `create`, nor `Authorization`, `PRIVATE-TOKEN` or `JOB-TOKEN`, which come from the authentication |
| `transport` | Connection and concurrency limits of the HTTP transport |
| `retry` | How a failed request is retried; see [Rate limiting](rate-limiting.md) |
| `mutationInterval` | The least time between two requests that change state; zero for no pacing |
| `conditionalCache` | Limits of the conditional (ETag) cache: `maxEntries`, `maxBodyBytes` and `maxBytes` of `ConditionalCacheConfiguration` |
| `rateLimitListener` | Receives the quota that responses report |
| `callObserver` | Observes every call |
| `allowInsecureHttp` | Allows `http://` to a remote host; off by default, and a loopback host never needs it |
| `flavor` | `GITLAB_COM`, `DEDICATED` or `SELF_MANAGED`; taken from the host unless set |
| `tier` | `FREE`, `PREMIUM` or `ULTIMATE`, for self-managed and Dedicated only |
| `pagination` | `perPage` and `maxPages` (or `unlimitedPages()`) |

The Javadoc of `GitLabClientConfiguration` has the defaults of the transport, retry, conditional cache and mutation
interval, and the limits of each option.

## Flavor and tier

An operation that needs a tier carries `@RequiresTier`; a generated resource API calls `requireTier(...)` first
(`GitLabResourceApi#requireTier`), so a call the configured tier lacks fails with `GitLabTierException` before any
request is sent. A tier cannot be set for gitlab.com: a subscription belongs to a top-level group, so one token can
reach groups of different tiers.

## Example

```java
GitLabClientConfiguration configuration = GitLabClientConfiguration.builder()
        .baseUri(URI.create("https://gitlab.example.com"))
        .tier(GitLabTier.ULTIMATE)
        .pagination(PaginationConfiguration.builder().perPage(100).maxPages(20).build())
        .build();

try (GitLabClient client = GitLabClients.create(
        GitLabAuthenticationProviders.personalToken(token), "my-app/1.0", configuration)) {
    GitLabCaller caller = GitLabCaller.of(client);
}
```
