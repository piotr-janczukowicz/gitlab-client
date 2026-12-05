package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.http.HttpHeaderNames.LINK;
import static io.github.piotr_janczukowicz.test.http.HttpResponses.ok;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.piotr_janczukowicz.gitlab.GitLabHeaders;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabKeysetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPage;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageNumberRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequestKind;
import io.github.piotr_janczukowicz.http.HttpBody;
import io.github.piotr_janczukowicz.http.HttpRequest;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.HttpStatus;
import io.github.piotr_janczukowicz.http.transport.HttpTransport;
import io.github.piotr_janczukowicz.json.JsonType;
import io.github.piotr_janczukowicz.json.JsonTypes;
import io.github.piotr_janczukowicz.test.TestClients;
import io.github.piotr_janczukowicz.test.http.HttpResponses;
import io.github.piotr_janczukowicz.test.http.HttpTransportMocks;
import io.github.piotr_janczukowicz.test.model.TestAttestation;
import io.github.piotr_janczukowicz.test.model.TestAttestations;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import io.github.piotr_janczukowicz.uri.PathTemplate;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

@UnitTest
class GitLabResourceApiListTest {

    private static final JsonType<List<TestAttestation>> ATTESTATIONS_TYPE = JsonTypes.listOf(TestAttestation.class);
    private static final String ATTESTATIONS = "{\"attestations\":[{\"repository_id\":1},{\"repository_id\":2}]}";

    private HttpTransport transport;

    @BeforeEach
    void setUpTransport() {
        transport = HttpTransportMocks.mock();
    }

    @Test
    void wrapperList_shouldExposeItems_whenItemsExtractorProvided() throws Exception {
        when(transport.execute(any())).thenReturn(ok(ATTESTATIONS));

        final GitLabPage<TestAttestation> page;
        try (final GitLabClient client = TestClients.client(transport)) {
            page = new PaginationApi(TestClients.caller(client)).listWrapped(GitLabPageRequest.byPage());
        }

        assertThat(page.items()).extracting(TestAttestation::repositoryId).containsExactly(1L, 2L);
    }

    @Test
    void wrapperList_shouldReturnEmptyItems_whenArrayNull() throws Exception {
        when(transport.execute(any())).thenReturn(ok("{\"attestations\":null}"));

        final GitLabPage<TestAttestation> page;
        try (final GitLabClient client = TestClients.client(transport)) {
            page = new PaginationApi(TestClients.caller(client)).listWrapped(GitLabPageRequest.byPage());
        }

        assertThat(page.items()).isEmpty();
    }

    @Test
    void wrapperList_shouldThrow_whenItemsExtractorNull() {
        final Throwable thrown;
        try (final GitLabClient client = TestClients.client(transport)) {
            thrown = catchThrowable(() -> new PaginationApi(TestClients.caller(client)).listWithNullItems());
        }

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("items");
    }

    @Test
    void wrapperList_shouldWalkToPageTwo_whenPageKindAndNextLink() throws Exception {
        when(transport.execute(any()))
                .thenReturn(linkedResponse(
                        "<https://gitlab.com/api/v4/attestations?page=2&per_page=1>; rel=\"next\"",
                        "{\"attestations\":[{\"repository_id\":1}]}"))
                .thenReturn(ok("{\"attestations\":[{\"repository_id\":2}]}"));

        final GitLabPage<TestAttestation> second;
        try (final GitLabClient client = TestClients.client(transport)) {
            second = new PaginationApi(TestClients.caller(client))
                    .listWrapped(GitLabPageNumberRequest.of(1, 1))
                    .next()
                    .orElseThrow();
        }

        assertThat(second.items()).extracting(TestAttestation::repositoryId).containsExactly(2L);
    }

    @Test
    void pageList_shouldExposeTotalCount_whenTheTotalHeaderIsGiven() throws Exception {
        when(transport.execute(any()))
                .thenReturn(HttpResponses.of(
                        HttpStatus.OK.code(),
                        Map.of(GitLabHeaders.TOTAL, List.of("9")),
                        HttpBody.of("[{\"repository_id\":1}]".getBytes(StandardCharsets.UTF_8))));

        final GitLabPage<TestAttestation> page;
        try (final GitLabClient client = TestClients.client(transport)) {
            page = new PaginationApi(TestClients.caller(client))
                    .listPages(GitLabPageRequest.byPage(), GitLabListSpec.pages(ATTESTATIONS_TYPE));
        }

        assertThat(page.totalCount()).isEqualTo(9);
    }

    @Test
    void pageList_shouldRejectExplicitPerPage_whenAboveMaxPerPage() {
        final Throwable thrown;
        try (final GitLabClient client = TestClients.client(transport)) {
            thrown = catchThrowable(() -> new PaginationApi(TestClients.caller(client))
                    .listPages(
                            GitLabPageNumberRequest.of(1, 31),
                            GitLabListSpec.pages(ATTESTATIONS_TYPE).withMaxPerPage(30)));
        }

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessage("perPage must be at most 30");
    }

    @Test
    void pageList_shouldThrow_whenAKeysetRequestMeetsAPageOnlySpec() {
        final Throwable thrown;
        try (final GitLabClient client = TestClients.client(transport)) {
            thrown = catchThrowable(() -> new PaginationApi(TestClients.caller(client))
                    .listPages(
                            GitLabKeysetRequest.of("id", "asc"),
                            GitLabListSpec.array(Set.of(GitLabPageRequestKind.PAGE), ATTESTATIONS_TYPE)));
        }

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("KEYSET");
    }

    @Test
    void pageList_shouldThrow_whenSpecNull() {
        final Throwable thrown;
        try (final GitLabClient client = TestClients.client(transport)) {
            thrown = catchThrowable(
                    () -> new PaginationApi(TestClients.caller(client)).listPages(GitLabPageRequest.byPage(), null));
        }

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("spec");
    }

    @Test
    void pageList_shouldOmitPerPage_whenWithoutPerPageFollowsLink() throws Exception {
        when(transport.execute(any()))
                .thenReturn(linkedResponse("<https://gitlab.com/api/v4/items?page=2>; rel=\"next\"", "[]"))
                .thenReturn(ok("[]"));

        try (final GitLabClient client = TestClients.client(transport)) {
            new PaginationApi(TestClients.caller(client))
                    .listPages(
                            GitLabPageRequest.byPage(),
                            GitLabListSpec.pages(ATTESTATIONS_TYPE)
                                    .withoutPerPage()
                                    .withoutPerPage()
                                    .withoutPerPage())
                    .next();
        }

        final ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(transport, times(2)).execute(captor.capture());

        assertThat(captor.getAllValues())
                .extracting(request -> request.uri().toString())
                .containsExactly("https://gitlab.com/api/v4/items?page=1", "https://gitlab.com/api/v4/items?page=2");
    }

    @Test
    void listValues_shouldRepeatTheParameter_whenTheQueryHoldsSeveralValues() throws Exception {
        when(transport.execute(any())).thenReturn(ok("[]"));

        try (final GitLabClient client = TestClients.client(transport)) {
            new PaginationApi(TestClients.caller(client))
                    .valuesOf(
                            Map.of("labels", List.of("a", "b")),
                            GitLabPageRequest.byPage(),
                            GitLabListSpec.pages(ATTESTATIONS_TYPE));
        }

        final ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(transport).execute(captor.capture());
        assertThat(captor.getValue().uri().toString()).contains("labels=a").contains("labels=b");
    }

    private static HttpResponse linkedResponse(final String link, final String body) {
        return HttpResponses.of(
                HttpStatus.OK.code(), Map.of(LINK, List.of(link)), HttpBody.of(body.getBytes(StandardCharsets.UTF_8)));
    }

    private static final class PaginationApi extends GitLabResourceApi {

        private PaginationApi(final GitLabCaller caller) {
            super(caller);
        }

        private GitLabPage<TestAttestation> listWrapped(final GitLabPageRequest request) throws IOException {
            return pageList(
                    PathTemplate.of("/attestations"),
                    Map.of(),
                    request,
                    GitLabListSpec.wrapped(
                            Set.of(GitLabPageRequestKind.PAGE),
                            JsonTypes.of(TestAttestations.class),
                            TestAttestations::attestations));
        }

        private GitLabPage<TestAttestation> listWithNullItems() throws IOException {
            return pageList(
                    PathTemplate.of("/attestations"),
                    Map.of(),
                    GitLabPageRequest.byPage(),
                    GitLabListSpec.wrapped(
                            Set.of(GitLabPageRequestKind.PAGE), JsonTypes.of(TestAttestations.class), null));
        }

        private GitLabPage<TestAttestation> listPages(
                final GitLabPageRequest request, final GitLabListSpec<TestAttestation> spec) throws IOException {
            return pageList(PathTemplate.of("/items"), Map.of(), request, spec);
        }

        private GitLabPage<TestAttestation> valuesOf(
                final Map<String, List<String>> query,
                final GitLabPageRequest request,
                final GitLabListSpec<TestAttestation> spec)
                throws IOException {
            return listValues(PathTemplate.of("/items"), query, request, spec);
        }
    }
}
