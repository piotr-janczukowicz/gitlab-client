package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.http.HttpMethod.GET;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.gitlab.pagination.GitLabKeysetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPage;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageNumberRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequestKind;
import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;
import io.github.piotr_janczukowicz.json.JsonTypes;
import io.github.piotr_janczukowicz.pagination.internal.NextPages;
import io.github.piotr_janczukowicz.testsupport.client.AbstractListWalkIntegrationTest;
import io.github.piotr_janczukowicz.testsupport.client.WireOptions;
import io.github.piotr_janczukowicz.testsupport.client.WireVendor;
import io.github.piotr_janczukowicz.uri.PathTemplate;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import nl.altindag.log.LogCaptor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GitLabListWalkIntegrationTest extends AbstractListWalkIntegrationTest<GitLabClient> {

    private static final PathTemplate ISSUES = PathTemplate.of("/projects/{id}/issues");
    private static final String ISSUES_PATH = "/api/v4/projects/group%2Fsub%2Fproject/issues";

    private static final GitLabListSpec<Issue> SPEC = GitLabListSpec.pages(JsonTypes.listOf(Issue.class));
    private static final String NUMBERED_PATH = "/api/v4/projects/1/issues";

    record Issue(long id, String title) {}

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
    }

    static final class IssuesApi extends GitLabResourceApi {

        IssuesApi(final GitLabCaller caller) {
            super(caller);
        }

        GitLabPage<Issue> issues(final String project, final GitLabPageRequest request) throws IOException {
            return pageList(ISSUES, Map.of("state", "opened"), request, JsonTypes.listOf(Issue.class), project);
        }

        GitLabPage<Issue> issues(
                final String project, final GitLabPageRequest request, final GitLabListSpec<Issue> spec)
                throws IOException {
            return pageList(ISSUES, Map.of("state", "opened"), request, spec, project);
        }

        GitLabPage<Issue> issuesOf(final Map<String, List<String>> query) throws IOException {
            return listValues(ISSUES, query, GitLabPageRequest.byPage(), SPEC, 1);
        }

        GitLabPage<Issue> issues(final HttpHeaders headers) throws IOException {
            return list(ISSUES, Map.of(), GitLabPageRequest.byPage(), SPEC, headers, 1);
        }
    }

    @Test
    void pageList_shouldReadEveryPageInOrderThroughRealRequests_whenEachPageNamesTheNextOne() throws IOException {
        final String base = HTTP.baseUri().toString().replaceAll("/$", "");
        HTTP.stub(
                GET,
                ISSUES_PATH,
                json("[{\"id\":1,\"title\":\"a\"},{\"id\":2,\"title\":\"b\"}]")
                        .header("Link", "<" + base + ISSUES_PATH + "?state=opened&page=2&per_page=2>; rel=\"next\"")
                        .header("X-Total", "5"),
                json("[{\"id\":3,\"title\":\"c\"},{\"id\":4,\"title\":\"d\"}]")
                        .header("Link", "<" + base + ISSUES_PATH + "?state=opened&page=3&per_page=2>; rel=\"next\""),
                json("[{\"id\":5,\"title\":\"e\"}]"));

        final List<Issue> issues;
        final Integer total;
        final GitLabClient client = client();
        final GitLabPage<Issue> first =
                new IssuesApi(GitLabCaller.of(client)).issues("group/sub/project", GitLabPageNumberRequest.of(1, 2));
        total = first.totalCount();
        issues = first.all();

        assertSoftly(softly -> {
            softly.assertThat(issues).extracting(Issue::id).containsExactly(1L, 2L, 3L, 4L, 5L);
            softly.assertThat(total).isEqualTo(5);
        });
        HTTP.verifyRequested(GET, ISSUES_PATH, 3);
        HTTP.verifyQueryParam(GET, ISSUES_PATH, "state", "opened");
        HTTP.verifyQueryParam(GET, ISSUES_PATH, "per_page", "2");
    }

    @Test
    void listValues_shouldRepeatTheParameter_whenItHasSeveralValues() throws IOException {
        HTTP.stub(GET, NUMBERED_PATH, json("[{\"id\":1,\"title\":\"a\"}]"));

        final List<Issue> issues;
        final GitLabClient client = client();
        issues = new IssuesApi(GitLabCaller.of(client))
                .issuesOf(Map.of("iids[]", List.of("1", "2")))
                .items();

        assertThat(issues).hasSize(1);
        HTTP.verifyQueryParam(GET, NUMBERED_PATH, "iids[]", "1");
        HTTP.verifyQueryParam(GET, NUMBERED_PATH, "iids[]", "2");
    }

    @Test
    void list_shouldSendTheHeaders_whenTheListHasItsOwn() throws IOException {
        HTTP.stub(GET, NUMBERED_PATH, json("[]"));

        final GitLabClient client = client();
        new IssuesApi(GitLabCaller.of(client)).issues(HttpHeaders.of("Accept", "application/vnd.test+json"));

        HTTP.verifyHeader(GET, NUMBERED_PATH, "Accept", "application/vnd.test+json");
    }

    @Test
    void list_shouldSendNoPageSize_whenTheSpecHasNone() throws IOException {
        HTTP.stub(GET, NUMBERED_PATH, json("[]"));

        final GitLabClient client = client();
        new IssuesApi(GitLabCaller.of(client)).issues("1", GitLabPageRequest.byPage(), SPEC.withoutPerPage());

        HTTP.verifyQueryParam(GET, NUMBERED_PATH, "page", "1");
        HTTP.verifyNoQueryParam(GET, NUMBERED_PATH, "per_page");
    }

    @Test
    void list_shouldSendTheLimitOfTheSpec_whenItIsBelowTheConfiguredSize() throws IOException {
        HTTP.stub(GET, NUMBERED_PATH, json("[]"));

        final GitLabClient client = client();
        new IssuesApi(GitLabCaller.of(client)).issues("1", GitLabPageRequest.byPage(), SPEC.withMaxPerPage(20));

        HTTP.verifyQueryParam(GET, NUMBERED_PATH, "per_page", "20");
    }

    @Test
    void pageParameters_shouldAddThePageAndItsSize_whenTheKindIsAccepted() {
        final HttpCall call;
        final GitLabClient client = client();
        call = GitLabCaller.of(client)
                .pageParameters(
                        HttpCall.get("/wrapped"), GitLabPageNumberRequest.of(3, 5), Set.of(GitLabPageRequestKind.PAGE));

        assertThat(call.query()).isEqualTo(Map.of("page", List.of("3"), "per_page", List.of("5")));
    }

    @Test
    void pageParameters_shouldRefuse_whenTheKindIsNotAccepted() {
        final GitLabClient client = client();
        final GitLabCaller caller = GitLabCaller.of(client);
        final HttpCall call = HttpCall.get("/wrapped");

        final Throwable thrown = catchThrowable(
                () -> caller.pageParameters(call, GitLabPageNumberRequest.of(3), Set.of(GitLabPageRequestKind.KEYSET)));

        assertThat(thrown)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not accept a PAGE page request");
    }

    @Test
    void pageList_shouldWalkByXNextPage_whenTheServerSendsNoLinkHeader() throws IOException {
        HTTP.stub(
                GET,
                ISSUES_PATH,
                json("[{\"id\":1,\"title\":\"a\"}]").header("X-Next-Page", "2"),
                json("[{\"id\":2,\"title\":\"b\"}]").header("X-Next-Page", ""));

        final List<Issue> issues;
        final GitLabClient client = client();
        issues = new IssuesApi(GitLabCaller.of(client))
                .issues("group/sub/project", GitLabPageRequest.byPage())
                .all();

        assertThat(issues).extracting(Issue::id).containsExactly(1L, 2L);
        HTTP.verifyRequested(GET, ISSUES_PATH, 2);
    }

    @Test
    void list_shouldSendTheKeysetCursorAsTheServerEncodedIt_whenTheLinkCarriesEncodedCharacters() throws IOException {
        final String base = HTTP.baseUri().toString().replaceAll("/$", "");
        final String path = "/api/v4/projects/1/issues";
        HTTP.stub(
                GET,
                path,
                json("[{\"id\":1,\"title\":\"a\"}]")
                        .header(
                                "Link",
                                "<" + base + path
                                        + "?pagination=keyset&order_by=id&sort=asc&per_page=1&cursor=ab%2Bc%3D%3D%2Fd%7Ce>;"
                                        + " rel=\"next\""),
                json("[{\"id\":2,\"title\":\"b\"}]"));

        final List<Issue> issues;
        final GitLabClient client = client();
        issues = GitLabCaller.of(client)
                .list(
                        HttpCall.get("/projects/1/issues"),
                        GitLabKeysetRequest.of("id", "asc", 1),
                        GitLabListSpec.pagesAndKeyset(JsonTypes.listOf(Issue.class)))
                .all();

        assertThat(issues).extracting(Issue::id).containsExactly(1L, 2L);
        HTTP.verifyQueryParam(GET, path, "cursor", "ab+c==/d|e");
    }

    @Test
    void pageList_shouldSendAKeysetRequest_whenTheListSpecAllowsKeyset() throws IOException {
        HTTP.stub(GET, ISSUES_PATH, json("[{\"id\":7,\"title\":\"k\"}]"));

        final List<Issue> issues;
        final GitLabClient client = client();
        issues = new IssuesApi(GitLabCaller.of(client))
                .issues(
                        "group/sub/project",
                        GitLabKeysetRequest.of("id", "asc", 1),
                        GitLabListSpec.pagesAndKeyset(JsonTypes.listOf(Issue.class)))
                .all();

        assertThat(issues).extracting(Issue::id).containsExactly(7L);
        HTTP.verifyQueryParam(GET, ISSUES_PATH, "pagination", "keyset");
        HTTP.verifyQueryParam(GET, ISSUES_PATH, "state", "opened");
    }

    @Test
    void list_shouldEndTheWalkAndWarn_whenTheLinkHasNoNextEvenIfXNextPageIsSet() throws IOException {
        HTTP.stub(
                GET,
                ISSUES_PATH,
                json("[{\"id\":1,\"title\":\"a\"}]")
                        .header("Link", "<" + HTTP.uri(ISSUES_PATH) + "?page=1>; rel=\"first\"")
                        .header("X-Next-Page", "2"));

        final List<Issue> issues;
        final List<String> warnings;
        try (LogCaptor logs = LogCaptor.forClass(NextPages.class)) {
            issues = new IssuesApi(GitLabCaller.of(client()))
                    .issues("group/sub/project", GitLabPageRequest.byPage())
                    .all();
            warnings = logs.getWarnLogs();
        }

        assertSoftly(softly -> {
            softly.assertThat(issues).extracting(Issue::id).containsExactly(1L);
            softly.assertThat(warnings).singleElement().asString().contains("X-Next-Page");
            HTTP.verifyRequested(GET, ISSUES_PATH, 1);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "next", "-1"})
    void list_shouldEndTheWalk_whenXNextPageIsNotAPositiveWholeNumber(final String value) throws IOException {
        HTTP.stub(GET, ISSUES_PATH, json("[{\"id\":1,\"title\":\"a\"}]").header("X-Next-Page", value));

        final List<Issue> issues = new IssuesApi(GitLabCaller.of(client()))
                .issues("group/sub/project", GitLabPageRequest.byPage())
                .all();

        assertThat(issues).hasSize(1);
        HTTP.verifyRequested(GET, ISSUES_PATH, 1);
    }

    @Test
    void list_shouldReplaceThePageParameter_whenTheQueryHoldsOneAndTheServerSendsXNextPage() throws IOException {
        HTTP.stub(
                GET,
                NUMBERED_PATH,
                Map.of("page", "1"),
                json("[{\"id\":1,\"title\":\"a\"}]").header("X-Next-Page", "2"));
        HTTP.stub(GET, NUMBERED_PATH, Map.of("page", "2"), json("[{\"id\":2,\"title\":\"b\"}]"));

        final List<Issue> issues = new IssuesApi(GitLabCaller.of(client()))
                .issues("1", GitLabPageRequest.byPage())
                .all();

        assertThat(issues).extracting(Issue::id).containsExactly(1L, 2L);
        HTTP.verifyRequested(GET, NUMBERED_PATH, 2);
    }

    @Test
    void list_shouldEndTheKeysetWalk_whenThereIsNoLinkEvenIfXNextPageIsSet() throws IOException {
        HTTP.stub(GET, NUMBERED_PATH, json("[{\"id\":1,\"title\":\"a\"}]").header("X-Next-Page", "2"));

        final List<Issue> issues = GitLabCaller.of(client())
                .list(
                        HttpCall.get("/projects/1/issues"),
                        GitLabKeysetRequest.of("id", "asc", 1),
                        GitLabListSpec.pagesAndKeyset(JsonTypes.listOf(Issue.class)))
                .all();

        assertThat(issues).hasSize(1);
        HTTP.verifyRequested(GET, NUMBERED_PATH, 1);
    }

    @Test
    void list_shouldSendNothing_whenAKeysetRequestAsksForMoreThan100PerPage() {
        HTTP.stub(GET, NUMBERED_PATH, json("[]"));
        final GitLabCaller caller = GitLabCaller.of(client());
        final HttpCall call = HttpCall.get("/projects/1/issues");
        final GitLabListSpec<Issue> spec = GitLabListSpec.pagesAndKeyset(JsonTypes.listOf(Issue.class));

        final Throwable thrown =
                catchThrowable(() -> caller.list(call, GitLabKeysetRequest.of("id", "asc", 101), spec));

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class);
        HTTP.verifyRequested(GET, NUMBERED_PATH, 0);
    }

    @Test
    void list_shouldWalkRelativeAndAbsoluteLinks_whenTheInstanceRunsUnderARelativeUrlRoot() throws IOException {
        final String root = "/gitlab/api/v4/projects/1/issues";
        HTTP.stub(
                GET,
                root,
                Map.of("page", "1"),
                json("[{\"id\":1,\"title\":\"a\"}]").header("Link", "<" + root + "?page=2>; rel=\"next\""));
        HTTP.stub(
                GET,
                root,
                Map.of("page", "2"),
                json("[{\"id\":2,\"title\":\"b\"}]").header("Link", "<" + HTTP.uri(root) + "?page=3>; rel=\"next\""));
        HTTP.stub(GET, root, Map.of("page", "3"), json("[{\"id\":3,\"title\":\"c\"}]"));
        final GitLabClient client = GitLabWireVendor.client(
                HTTP.uri("/gitlab"),
                WireOptions.defaults(),
                AuthenticationProviders.bearer("token"),
                HttpHeaders.empty());

        final List<Issue> issues =
                new IssuesApi(GitLabCaller.of(client)).issuesOf(Map.of()).all();
        client.close();

        assertThat(issues).extracting(Issue::id).containsExactly(1L, 2L, 3L);
        HTTP.verifyRequested(GET, root, 3);
    }

    @Test
    void list_shouldKeepTheEncodedProjectPath_whenTheLinkIsRelativeAndNamesIt() throws IOException {
        HTTP.stub(
                GET,
                ISSUES_PATH,
                Map.of("page", "1"),
                json("[{\"id\":1,\"title\":\"a\"}]").header("Link", "<" + ISSUES_PATH + "?page=2>; rel=\"next\""));
        HTTP.stub(GET, ISSUES_PATH, Map.of("page", "2"), json("[{\"id\":2,\"title\":\"b\"}]"));

        final List<Issue> issues = new IssuesApi(GitLabCaller.of(client()))
                .issues("group/sub/project", GitLabPageRequest.byPage())
                .all();

        assertThat(issues).extracting(Issue::id).containsExactly(1L, 2L);
        HTTP.verifyRequested(GET, ISSUES_PATH, 2);
    }
}
