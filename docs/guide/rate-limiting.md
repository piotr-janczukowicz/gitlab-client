# Rate limiting in depth

Previous: [Authentication in depth](authentication.md) · Next: [Exception handling](exception-handling.md) · [Guide index](README.md)

GitLab answers a rate-limited request with `429`; see
[user and IP rate limits](https://docs.gitlab.com/administration/settings/user_and_ip_rate_limits/) and
[GitLab.com rate limits](https://docs.gitlab.com/user/gitlab_com/rate_limits/). The client waits and retries for you.

## Configuring

`RetryConfiguration` holds the rate-limit options: the longest wait the client accepts (`maxRateLimitWait`), the number
of attempts (`maxRateLimitAttempts`), the backoff and the jitter. You can tune them, but you cannot switch the handling
off.

```java
RetryConfiguration retry = RetryConfiguration.builder()
        .maxRateLimitWait(Duration.ofMinutes(2))
        .maxRateLimitAttempts(3)
        .build();
GitLabClientConfiguration configuration =
        GitLabClientConfiguration.builder().settings(s -> s.retry(retry)).build();
```

## How a limit is read

- A response is rate-limited when its status is `429`, never because of its text: the body is configurable, and no other
  status is a rate limit, so a `403` is never one.
- `Retry-After`, the seconds until the quota is restored, is the wait that GitLab asks for. When it is missing or not a
  positive number, the retry layer waits its own default and doubles it per limit.
- When `RateLimit-Remaining` is zero and `RateLimit-Name` is absent or names a general throttle
  (`throttle_authenticated_api`, `throttle_unauthenticated_api`, `throttle_authenticated_web`,
  `throttle_unauthenticated_web`), the throttle that the headers describe fired. It holds back every request of the
  credential until `RateLimit-Reset`, a Unix time.
- When it is zero and the name is another throttle, such as the Files API, packages, Git LFS, deprecated API or
  protected paths throttles, the throttle covers only some endpoints. It holds back only requests with the same method
  and path until the reset.
- Otherwise the `429` is an application limit, such as issue creation, that the headers do not describe. It holds back
  only requests with the same method and path, so a limit of a day on creating projects does not stop reads.

## Used-up quota

A successful response from a general throttle with `RateLimit-Remaining` zero and a reset still ahead holds the next
requests of the credential until the reset, as GitLab advises. A success that uses up a narrow throttle holds nothing
back. The response itself is returned unchanged.

## Long waits fail fast

A wait is accepted up to `maxRateLimitWait` of `RetryConfiguration`. A longer wait is not slept: the call throws
`GitLabRateLimitException`. A block is held for at most `maxRateLimitBlock`. The exception gives `retryAt()`,
`limitName()` for the throttle that refused the request, and `rateLimit()` for the quota the headers describe:

```java
try {
    return caller.fetch(HttpCall.get("/user"), Me.class);
} catch (GitLabRateLimitException e) {
    e.retryAt().ifPresent(at -> log.warn("GitLab rate limit, retry after {}", at));
    throw e;
}
```

## Credentials

Blocks, escalations and cached responses belong to one credential and are never shared between credentials. A token is
identified by a digest of its value, never by the value. A provider made with an identity, such as
`AuthenticationProviders.bearer(identity, supplier)`, is identified by that identity, so a token that rotates during a
block does not release it.

A call that sets `Authorization`, `PRIVATE-TOKEN` or `JOB-TOKEN` itself is sent with that token only. Its blocks and
cached responses are kept under that token, apart from the client's, and its quota is not reported to
`lastRateLimit()` or the listener.

## Unauthenticated requests

`AuthenticationProviders.none()` sends no `Authorization` header. GitLab limits unauthenticated requests per IP address.
The client keeps them under one anonymous credential, and it cannot see other processes on the same IP address.
Authenticated and unauthenticated requests never share a block or a cached response.

## Conditional requests

The client makes repeated `GET` requests conditional on its own:

- A 200 response with an `ETag` or `Last-Modified` header (and no `no-store`) is kept in memory.
- The next `GET` of the same URL is sent with `If-None-Match` or `If-Modified-Since`.
- A 304 returns the kept response, and its headers refresh the rate-limit state.
- The cache is keyed by the credential, `Accept` and `Sudo`, so one user's response is never replayed for another.
- Writes are never cached, and the cache cannot be switched off.

Defaults: 64 entries, 1 MiB per body and 4 MiB in all. Each limit is at least 1.

```java
GitLabClientConfiguration.builder()
        .settings(s -> s.conditionalCache(ConditionalCacheConfiguration.builder()
                .maxEntries(256)
                .maxBodyBytes(2 * 1024 * 1024)
                .maxBytes(16L * 1024 * 1024)
                .build()))
        .build();
```

## Concurrency and pacing

Up to 100 requests run at once by default (`maxConcurrentRequests` of `HttpTransportConfiguration`, from 1 to 100).
`mutationInterval` spaces requests that change state, which keeps a bulk update under an application limit before GitLab
has to refuse it; it is zero by default, because GitLab documents no minimum. The client always shares a wait between
concurrent calls of the same credential (`coordinateRateLimits` of `RetryConfiguration` cannot be switched off), so
threads do not all hit the limit in turn.

```java
GitLabClientConfiguration.builder()
        .settings(s -> s.transport(t -> t.maxConcurrentRequests(4)).mutationInterval(Duration.ofSeconds(1)))
        .build();
```

## Monitoring

`client.lastRateLimit()` returns the latest `GitLabRateLimitSnapshot` as an `Optional`, `client.lastRateLimit(name)` the
latest one of a named throttle, and `client.lastRateLimits()` the latest one of every throttle seen. To see the quota of
every response, set a `rateLimitListener` on the configuration; `rateLimitEventListener` of `RetryConfiguration` reports
the waits.
