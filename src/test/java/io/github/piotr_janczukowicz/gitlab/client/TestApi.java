package io.github.piotr_janczukowicz.gitlab.client;

import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPage;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.uri.PathTemplate;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class TestApi extends GitLabResourceApi {

    TestApi(final GitLabCaller caller) {
        super(caller);
    }

    @Override
    public HttpCall get(final PathTemplate path, final Object... values) {
        return super.get(path, values);
    }

    @Override
    public HttpCall post(final PathTemplate path, final Object... values) {
        return super.post(path, values);
    }

    @Override
    public HttpCall post(final URI uri) {
        return super.post(uri);
    }

    @Override
    public HttpCall put(final PathTemplate path, final Object... values) {
        return super.put(path, values);
    }

    @Override
    public HttpCall patch(final PathTemplate path, final Object... values) {
        return super.patch(path, values);
    }

    @Override
    public HttpCall delete(final PathTemplate path, final Object... values) {
        return super.delete(path, values);
    }

    public String text(final HttpCall call) throws IOException {
        return fetchText(call);
    }

    public Optional<String> textIfFound(final HttpCall call) throws IOException {
        return findText(call);
    }

    public <T> GitLabPage<T> values(
            final PathTemplate path,
            final Map<String, List<String>> query,
            final GitLabPageRequest request,
            final GitLabListSpec<T> spec)
            throws IOException {
        return listValues(path, query, request, spec);
    }

    void requireTierOf(final GitLabTier required, final String operation) {
        requireTier(required, operation);
    }
}
