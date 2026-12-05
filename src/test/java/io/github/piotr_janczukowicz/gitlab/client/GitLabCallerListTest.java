package io.github.piotr_janczukowicz.gitlab.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.gitlab.client.internal.ClientStacks;
import io.github.piotr_janczukowicz.gitlab.client.pagination.GitLabListSpec;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabKeysetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabOffsetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPage;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequestKind;
import io.github.piotr_janczukowicz.http.HttpBody;
import io.github.piotr_janczukowicz.http.HttpResponse;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.http.client.authentication.AuthenticationProviders;
import io.github.piotr_janczukowicz.json.JsonDecodeException;
import io.github.piotr_janczukowicz.json.JsonType;
import io.github.piotr_janczukowicz.json.JsonTypes;
import io.github.piotr_janczukowicz.pagination.PaginationConfiguration;
import io.github.piotr_janczukowicz.pagination.PaginationException;
import io.github.piotr_janczukowicz.pagination.internal.NextPages;
import io.github.piotr_janczukowicz.test.http.HttpResponses;
import io.github.piotr_janczukowicz.test.http.LinkHeaders;
import io.github.piotr_janczukowicz.test.http.ScriptedTransport;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import nl.altindag.log.LogCaptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@UnitTest
class GitLabCallerListTest {

    private static final URI BASE = URI.create("https://gitlab.example.test");
    private static final String API = "https://gitlab.example.test/api/v4";
    private static final JsonType<List<String>> STRINGS = JsonTypes.listOf(String.class);
    private static final GitLabListSpec<String> OFFSET = GitLabListSpec.offset(STRINGS);
    private static final GitLabListSpec<String> KEYSET = GitLabListSpec.offsetAndKeyset(STRINGS);

    private final List<GitLabClient> clients = new ArrayList<>();

    @Test
    void list_shouldRefuseACallThatIsNotAGet_whenTheCallPosts() {
        final ScriptedTransport script = ScriptedTransport.replying();

        final Throwable thrown = failure(script, HttpCall.post("/projects"), GitLabPageRequest.byPage(), OFFSET);

        assertThat(thrown)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("a list call must be a GET, not POST");
    }

    @Test
    void list_shouldRefuseACallWithABody_whenTheCallIsAGet() {
        final ScriptedTransport script = ScriptedTransport.replying();
        final HttpCall call = HttpCall.get("/projects").withBody(HttpBody.of("{}".getBytes(StandardCharsets.UTF_8)));

        final Throwable thrown = failure(script, call, GitLabPageRequest.byPage(), OFFSET);

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessage("a list call must not have a body");
    }

    @Test
    void list_shouldRefuse_whenAnArgumentIsNull() {
        final ScriptedTransport script = ScriptedTransport.replying();
        final Throwable noRequest = failure(script, HttpCall.get("/projects"), null, OFFSET);
        final Throwable noSpec = failure(script, HttpCall.get("/projects"), GitLabPageRequest.byPage(), null);

        assertSoftly(softly -> {
            softly.assertThat(noRequest).isInstanceOf(NullPointerException.class);
            softly.assertThat(noSpec).isInstanceOf(NullPointerException.class);
        });
    }

    @Test
    void list_shouldRefuseTheKindBeforeSending_whenTheListIsOffsetOnly() {
        final ScriptedTransport script = ScriptedTransport.replying();

        final Throwable thrown =
                failure(script, HttpCall.get("/projects"), GitLabKeysetRequest.of("id", "asc"), OFFSET);

        assertThat(thrown)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("unsupported pagination request: this list does not accept a KEYSET page request; it"
                        + " accepts [NONE, OFFSET]");
        assertThat(script.calls()).isZero();
    }

    @Test
    void list_shouldRefuseAPageSizeAbove100_whenAKeysetRequestNamesOne() {
        final ScriptedTransport script = ScriptedTransport.replying();

        final Throwable thrown =
                failure(script, HttpCall.get("/projects"), GitLabKeysetRequest.of("id", "asc", 101), KEYSET);

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("100");
    }

    @Test
    void list_shouldRequestPageOneWithThePageSize_whenAnOffsetRequestIsGiven() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page("[\"a\"]"));
        final HttpCall call = HttpCall.get("/projects/1/issues").withQuery(Map.of("state", "opened"));

        final GitLabPage<String> first = list(script, call, GitLabPageRequest.byPage(), OFFSET, 50);

        assertSoftly(softly -> {
            softly.assertThat(script.request(0).uri().getRawPath()).isEqualTo("/api/v4/projects/1/issues");
            softly.assertThat(script.request(0).uri().getRawQuery()).isEqualTo("state=opened&page=1&per_page=50");
            softly.assertThat(first.items()).containsExactly("a");
            softly.assertThat(first.pageCount()).isEqualTo(1);
        });
    }

    @Test
    void list_shouldSendOnlyTheBaseQuery_whenTheRequestAddsNoParameters() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page("[]"));
        final HttpCall call = HttpCall.get("/projects").withQuery(Map.of("owned", "true"));

        list(script, call, GitLabPageRequest.none(), OFFSET, 100);

        assertThat(script.request(0).uri().getRawQuery()).isEqualTo("owned=true");
    }

    @Test
    void list_shouldSendTheLimitOfTheSpec_whenItIsBelowTheConfiguredSize() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page("[]"));

        list(script, HttpCall.get("/projects"), GitLabPageRequest.byPage(), OFFSET.withMaxPerPage(30), 100);

        assertThat(script.request(0).uri().getRawQuery()).isEqualTo("page=1&per_page=30");
    }

    @Test
    void list_shouldSendNoPageSize_whenTheSpecHasNone() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page("[]"));

        list(script, HttpCall.get("/projects"), GitLabPageRequest.byPage(), OFFSET.withoutPerPage(), 100);

        assertThat(script.request(0).uri().getRawQuery()).isEqualTo("page=1");
    }

    @Test
    void list_shouldFollowTheLinkThroughEveryPage_whenEachPageNamesTheNextOne() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", next(API + "/projects?page=2&per_page=100")),
                page("[\"b\"]", "Link", next(API + "/projects?page=3&per_page=100")),
                page("[\"c\"]"));

        final List<String> items =
                first(script, GitLabPageRequest.byPage(), OFFSET).all();

        assertThat(items).containsExactly("a", "b", "c");
    }

    @Test
    void list_shouldEndTheWalk_whenTheLinkHasNoNextEvenIfXNextPageIsSet() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", "<" + API + "/projects?page=1>; rel=\"first\"", "X-Next-Page", "2"));

        final Optional<GitLabPage<String>> second =
                first(script, GitLabPageRequest.byPage(), OFFSET).next();

        assertThat(second).isEmpty();
        assertThat(script.calls()).isEqualTo(1);
    }

    @Test
    void list_shouldWarn_whenTheLinkHasNoNextButXNextPageNamesAPage() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", "<" + API + "/projects?page=1>; rel=\"first\"", "X-Next-Page", "3"));

        try (LogCaptor logs = LogCaptor.forClass(NextPages.class)) {
            first(script, GitLabPageRequest.byPage(), OFFSET).next();

            assertThat(logs.getWarnLogs())
                    .singleElement()
                    .asString()
                    .contains("X-Next-Page")
                    .contains("rel=\"next\"")
                    .doesNotContain(API);
        }
    }

    @Test
    void list_shouldNotWarn_whenTheLinkHasNoNextAndXNextPageIsEmpty() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", "<" + API + "/projects?page=1>; rel=\"first\"", "X-Next-Page", ""));

        try (LogCaptor logs = LogCaptor.forClass(NextPages.class)) {
            first(script, GitLabPageRequest.byPage(), OFFSET).next();

            assertThat(logs.getWarnLogs()).isEmpty();
        }
    }

    @Test
    void list_shouldRequestTheNextPageNumber_whenThereIsNoLinkHeaderButXNextPageIs() throws IOException {
        final ScriptedTransport script =
                ScriptedTransport.replying(page("[\"a\"]", "X-Next-Page", "2"), page("[\"b\"]", "X-Next-Page", ""));

        final List<String> items =
                first(script, GitLabPageRequest.byPage(), OFFSET).all();

        assertThat(items).containsExactly("a", "b");
        assertThat(script.request(1).uri().getRawQuery()).isEqualTo("page=2&per_page=100");
    }

    @Test
    void list_shouldAddThePageParameter_whenTheFirstRequestHadNone() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page("[\"a\"]", "X-Next-Page", "2"), page("[]"));
        final HttpCall call = HttpCall.get("/projects").withQuery(Map.of("owned", "true"));

        list(script, call, GitLabPageRequest.none(), OFFSET, 100).next();

        assertThat(script.request(1).uri().getRawQuery()).isEqualTo("owned=true&page=2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "0", "-1", "abc", "1.5", "99999999999999999999"})
    void list_shouldEndTheWalk_whenXNextPageIsNotAPositiveWholeNumber(final String value) throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page("[\"a\"]", "X-Next-Page", value));

        final Optional<GitLabPage<String>> next =
                first(script, GitLabPageRequest.byPage(), OFFSET).next();

        assertThat(next).isEmpty();
        assertThat(script.calls()).isEqualTo(1);
    }

    @Test
    void list_shouldReadTheTotal_whenGitLabSendsXTotal() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page("[\"a\"]", "X-Total", "42"));

        final GitLabPage<String> first = first(script, GitLabPageRequest.byPage(), OFFSET);

        assertThat(first.totalCount()).isEqualTo(42);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "-1"})
    void list_shouldReadNoTotal_whenXTotalIsUnusable(final String value) throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page("[\"a\"]", "X-Total", value));

        final GitLabPage<String> first = first(script, GitLabPageRequest.byPage(), OFFSET);

        assertThat(first.totalCount()).isNull();
    }

    @Test
    void list_shouldReadAnEmptyPageWithItsTotal_whenTheAnswerIsNoContent() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(HttpResponses.response(204, null, "X-Total", "0"));

        final GitLabPage<String> first = first(script, GitLabPageRequest.byPage(), OFFSET);

        assertSoftly(softly -> {
            softly.assertThat(first.items()).isEmpty();
            softly.assertThat(first.totalCount()).isZero();
        });
    }

    @Test
    void list_shouldResolveARelativeLinkAndKeepTheEncodedPath_whenTheLinkIsNotAbsolute() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", "</api/v4/projects/a%2Fb/issues?page=2>; rel=\"next\""), page("[\"b\"]"));
        final HttpCall call = HttpCall.get("/projects/a%2Fb/issues");

        list(script, call, GitLabPageRequest.byPage(), OFFSET, 100).all();

        assertThat(script.request(1).uri().getRawPath()).isEqualTo("/api/v4/projects/a%2Fb/issues");
    }

    @Test
    void list_shouldSendTheHeadersOfTheCallOnEveryPage_whenTheCallImpersonatesAUser() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", next(API + "/projects?page=2&per_page=100")), page("[\"b\"]"));
        final HttpCall call = HttpCall.get("/projects").withHeader("Sudo", "alice");

        list(script, call, GitLabPageRequest.byPage(), OFFSET, 100).all();

        assertThat(script.requests())
                .allSatisfy(request -> assertThat(request.headers().get("Sudo")).contains("alice"));
    }

    @Test
    void next_shouldExplainTheOrigin_whenTheLinkNamesAnotherSchemeOfTheSameHost() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", next("http://gitlab.example.test/api/v4/projects?page=2")));
        final GitLabPage<String> first = first(script, GitLabPageRequest.byPage(), OFFSET);

        final Throwable thrown = catchThrowable(first::next);

        assertThat(thrown)
                .isInstanceOf(PaginationException.class)
                .hasMessageContaining("outside the API base URI")
                .hasMessageContaining("the Link scheme, host or port differs from the base URI: configure the client"
                        + " with the host name the server answers with, which a proxy may change");
    }

    @Test
    void next_shouldNotHint_whenTheLinkLeavesTheApiPath() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", next("https://gitlab.example.test/other/projects?page=2")));
        final GitLabPage<String> first = first(script, GitLabPageRequest.byPage(), OFFSET);

        final Throwable thrown = catchThrowable(first::next);

        assertThat(thrown)
                .isInstanceOf(PaginationException.class)
                .hasMessageNotContaining("host name the server answers with");
    }

    @Test
    void next_shouldRefuseAPageTheWalkHasMovedPast_whenAnEarlierPageIsAdvancedAgain() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", next(API + "/projects?page=2&per_page=100")), page("[\"b\"]"));
        final GitLabPage<String> first = first(script, GitLabPageRequest.byPage(), OFFSET);
        first.next();

        final Throwable thrown = catchThrowable(first::next);

        assertThat(thrown)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("this page is not the latest of its walk: a walk goes forward only, so advance from the"
                        + " page that next() returned last");
    }

    @Test
    void list_shouldSendTheFourKeysetParameters_whenAKeysetRequestIsGiven() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page("[\"a\"]"));

        first(script, GitLabKeysetRequest.of("id", "desc", 20), KEYSET);

        assertThat(script.request(0).uri().getRawQuery())
                .isEqualTo("pagination=keyset&order_by=id&sort=desc&per_page=20");
    }

    @Test
    void list_shouldFollowTheKeysetLinkVerbatim_whenItCarriesACursorTheClientDoesNotKnow() throws IOException {
        final String cursor = API + "/projects?pagination=keyset&order_by=id&sort=asc&per_page=100&id_after=a%2Bb%3D";
        final ScriptedTransport script =
                ScriptedTransport.replying(page("[\"a\"]", "Link", next(cursor)), page("[\"b\"]"));

        final List<String> items =
                first(script, GitLabKeysetRequest.of("id", "asc"), KEYSET).all();

        assertThat(items).containsExactly("a", "b");
        assertThat(script.request(1).uri()).hasToString(cursor);
    }

    @Test
    void list_shouldEndTheKeysetWalk_whenThereIsNoLinkEvenIfXNextPageIsSet() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page("[\"a\"]", "X-Next-Page", "2"));

        final Optional<GitLabPage<String>> next =
                first(script, GitLabKeysetRequest.of("id", "asc"), KEYSET).next();

        assertThat(next).isEmpty();
        assertThat(script.calls()).isEqualTo(1);
    }

    @Test
    void list_shouldEndTheKeysetWalk_whenTheLinkHasNoNext() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", "<" + API + "/projects?page=1>; rel=\"first\"", "X-Next-Page", "2"));

        final Optional<GitLabPage<String>> next =
                first(script, GitLabKeysetRequest.of("id", "asc"), KEYSET).next();

        assertThat(next).isEmpty();
    }

    @Test
    void list_shouldReadNoTotal_whenAKeysetAnswerHasNoXTotal() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page("[\"a\"]"));

        final GitLabPage<String> first = first(script, GitLabKeysetRequest.of("id", "asc"), KEYSET);

        assertThat(first.totalCount()).isNull();
    }

    @Test
    void list_shouldStillFallBackToXNextPage_whenAnOffsetRequestIsMadeOnAKeysetCapableList() throws IOException {
        final ScriptedTransport script =
                ScriptedTransport.replying(page("[\"a\"]", "X-Next-Page", "2"), page("[\"b\"]"));

        final List<String> items =
                first(script, GitLabOffsetRequest.of(1), KEYSET).all();

        assertThat(items).containsExactly("a", "b");
    }

    @Test
    void list_shouldSendTheHeadersOfTheCallOnEveryKeysetPage_whenTheListIsReadAsAnotherUser() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", next(API + "/projects?pagination=keyset&id_after=1")), page("[\"b\"]"));
        final HttpCall call = HttpCall.get("/projects").withHeader("Sudo", "alice");

        list(script, call, GitLabKeysetRequest.of("id", "asc"), KEYSET, 100).all();

        assertThat(script.requests())
                .allSatisfy(request -> assertThat(request.headers().get("Sudo")).contains("alice"));
    }

    @Test
    void wrapped_shouldReadAnObjectAndNoTotal_whenTheBodyWrapsTheArray() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page("{\"items\":[\"a\"]}", "X-Total", "9"));
        final GitLabListSpec<String> spec = GitLabListSpec.wrapped(
                Set.of(GitLabPageRequestKind.OFFSET), JsonTypes.of(Wrapper.class), Wrapper::items);

        final GitLabPage<String> first = first(script, GitLabPageRequest.byPage(), spec);

        assertSoftly(softly -> {
            softly.assertThat(first.items()).containsExactly("a");
            softly.assertThat(first.totalCount()).isNull();
        });
    }

    @Test
    void array_shouldWalkThePagesOfTheGivenKinds_whenTheKindsAreChosenByTheCaller() throws IOException {
        final ScriptedTransport script =
                ScriptedTransport.replying(page("[\"a\"]", "X-Next-Page", "2"), page("[\"b\"]"));
        final GitLabListSpec<String> spec =
                GitLabListSpec.array(Set.of(GitLabPageRequestKind.OFFSET, GitLabPageRequestKind.KEYSET), STRINGS);

        final List<String> items =
                first(script, GitLabPageRequest.byPage(), spec).all();

        assertThat(items).containsExactly("a", "b");
    }

    @Test
    void list_shouldReplaceThePageParameter_whenTheQueryHoldsOneAndTheFallbackFollowsTheHeader() throws IOException {
        final ScriptedTransport script =
                ScriptedTransport.replying(page("[\"a\"]", "X-Next-Page", "4"), page("[\"b\"]"));
        final HttpCall call = HttpCall.get("/projects").withQuery(Map.of("page", "3"));

        final List<String> items =
                list(script, call, GitLabPageRequest.none(), OFFSET, 100).all();

        assertThat(items).containsExactly("a", "b");
        assertThat(script.request(0).uri().getRawQuery()).isEqualTo("page=3");
        assertThat(script.request(1).uri().getRawQuery()).isEqualTo("page=4");
    }

    @Test
    void list_shouldKeepTheParametersOfTheLinkedPage_whenTheFallbackFollowsALinkedPage() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", next(API + "/projects?page=2&per_page=100&token=ab%2Bc")),
                page("[\"b\"]", "X-Next-Page", "3"),
                page("[\"c\"]"));

        first(script, GitLabPageRequest.byPage(), OFFSET).all();

        assertThat(script.request(2).uri().getRawQuery()).isEqualTo("page=3&per_page=100&token=ab%2Bc");
    }

    @Test
    void list_shouldKeepThePaginationParametersOfTheQuery_whenTheRequestAsksForNone() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page("[\"a\"]"));
        final HttpCall call = HttpCall.get("/projects").withQuery(Map.of("page", "9", "per_page", "5"));

        list(script, call, GitLabPageRequest.none(), OFFSET, 100);

        assertThat(script.request(0).uri().getRawQuery()).contains("page=9").contains("per_page=5");
    }

    @Test
    void list_shouldResolveARelativeLinkAgainstTheFollowedLink_whenTheWalkContinues() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", next(API + "/projects/first/list?page=2")),
                page("[\"b\"]", "Link", "<more?page=3>; rel=\"next\""),
                page("[\"c\"]"));

        first(script, GitLabPageRequest.byPage(), OFFSET).all();

        assertThat(script.request(2).uri()).hasToString(API + "/projects/first/more?page=3");
    }

    @Test
    void next_shouldRemainRetryable_whenTheDecoderFailsOnTheNextPage() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", next(API + "/projects?page=2&per_page=100")), page("{}"), page("[\"b\"]"));
        final GitLabPage<String> first = first(script, GitLabPageRequest.byPage(), OFFSET);

        final Throwable thrown = catchThrowable(first::next);
        final Optional<GitLabPage<String>> second = first.next();

        assertThat(thrown).isInstanceOf(JsonDecodeException.class);
        assertThat(second).isPresent();
        assertThat(script.request(2).uri()).isEqualTo(script.request(1).uri());
    }

    @Test
    void next_shouldReturnEmpty_whenTheMaxPagesAreReadAndThereIsNoNextLink() throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(
                page("[\"a\"]", "Link", next(API + "/projects?page=2&per_page=100")), page("[\"b\"]"));

        final Optional<GitLabPage<String>> third;
        try (GitLabClient client = client(script, 100, 2)) {
            third = GitLabCaller.of(client)
                    .list(HttpCall.get("/projects"), GitLabPageRequest.byPage(), OFFSET)
                    .next()
                    .orElseThrow()
                    .next();
        }

        assertThat(third).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"message\":\"not a list\",\"token\":\"secret\"}", "\"text\"", "42", "null", " "})
    void list_shouldFailWithoutQuotingTheBody_whenTheBodyIsNotAJsonArray(final String body) {
        final ScriptedTransport script = ScriptedTransport.replying(page(body));

        final Throwable thrown = failure(script, HttpCall.get("/projects"), GitLabPageRequest.byPage(), OFFSET);

        assertThat(thrown)
                .isInstanceOf(JsonDecodeException.class)
                .hasMessageContaining("JSON array")
                .hasMessageNotContaining("secret");
    }

    @Test
    void list_shouldFail_whenASuccessfulAnswerHasNoBody() {
        final ScriptedTransport script = ScriptedTransport.replying(HttpResponses.response(200, null));

        final Throwable thrown = failure(script, HttpCall.get("/projects"), GitLabPageRequest.byPage(), OFFSET);

        assertThat(thrown).isInstanceOf(IllegalStateException.class).hasMessageContaining("no body");
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "  [ ]", "\r\n[]"})
    void list_shouldReadNoItems_whenTheBodyIsAnEmptyArrayWithWhitespace(final String body) throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page(body));

        final GitLabPage<String> first = first(script, GitLabPageRequest.byPage(), OFFSET);

        assertThat(first.items()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"[\"a\"]", "  [ \"a\" ]", "\n\t[\r\n\"a\"]"})
    void list_shouldReadTheItem_whenTheBodyIsAnArrayWithLeadingWhitespace(final String body) throws IOException {
        final ScriptedTransport script = ScriptedTransport.replying(page(body));

        final GitLabPage<String> first = first(script, GitLabPageRequest.byPage(), OFFSET);

        assertThat(first.items()).containsExactly("a");
    }

    @Test
    void list_shouldFail_whenTheArrayHoldsAnItemOfTheWrongShape() {
        final ScriptedTransport script = ScriptedTransport.replying(page("[{\"id\":\"not a number\"}]"));
        final GitLabListSpec<Item> spec = GitLabListSpec.offset(JsonTypes.listOf(Item.class));

        final Throwable thrown;
        try (GitLabClient client = client(script, 100)) {
            thrown = catchThrowable(
                    () -> GitLabCaller.of(client).list(HttpCall.get("/projects"), GitLabPageRequest.byPage(), spec));
        }

        assertThat(thrown).isInstanceOf(JsonDecodeException.class);
    }

    @Test
    void pageParameters_shouldAddThePageAndItsSize_whenTheKindIsAccepted() {
        final ScriptedTransport script = ScriptedTransport.replying();

        final HttpCall call;
        try (GitLabClient client = client(script, 100)) {
            call = GitLabCaller.of(client)
                    .pageParameters(
                            HttpCall.get("/projects"),
                            GitLabOffsetRequest.of(2, 30),
                            Set.of(GitLabPageRequestKind.OFFSET));
        }

        assertThat(call.query()).containsEntry("page", List.of("2")).containsEntry("per_page", List.of("30"));
    }

    @Test
    void pageParameters_shouldRefuse_whenTheKindIsNotAccepted() {
        final ScriptedTransport script = ScriptedTransport.replying();

        final Throwable thrown;
        try (GitLabClient client = client(script, 100)) {
            thrown = catchThrowable(() -> GitLabCaller.of(client)
                    .pageParameters(
                            HttpCall.get("/projects"),
                            GitLabKeysetRequest.of("id", "asc"),
                            Set.of(GitLabPageRequestKind.OFFSET)));
        }

        assertThat(thrown)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not accept a KEYSET page request");
    }

    private record Wrapper(List<String> items) {}

    private record Item(long id) {}

    @AfterEach
    void closeClients() {
        clients.forEach(GitLabClient::close);
        clients.clear();
    }

    private GitLabClient open(final GitLabClient client) {
        clients.add(client);
        return client;
    }

    private static HttpResponse page(final String json, final String... headers) {
        return HttpResponses.response(200, json, headers);
    }

    private static String next(final String uri) {
        return LinkHeaders.next(uri);
    }

    private GitLabPage<String> first(
            final ScriptedTransport script, final GitLabPageRequest request, final GitLabListSpec<String> spec)
            throws IOException {
        return list(script, HttpCall.get("/projects"), request, spec, 100);
    }

    private GitLabPage<String> list(
            final ScriptedTransport script,
            final HttpCall call,
            final GitLabPageRequest request,
            final GitLabListSpec<String> spec,
            final int perPage)
            throws IOException {
        final GitLabClient client = open(client(script, perPage));
        return GitLabCaller.of(client).list(call, request, spec);
    }

    private static Throwable failure(
            final ScriptedTransport script,
            final HttpCall call,
            final GitLabPageRequest request,
            final GitLabListSpec<String> spec) {
        try (GitLabClient client = client(script, 100)) {
            return catchThrowable(() -> GitLabCaller.of(client).list(call, request, spec));
        }
    }

    private static GitLabClient client(final ScriptedTransport script, final int perPage) {
        return client(script, perPage, Integer.MAX_VALUE);
    }

    private static GitLabClient client(final ScriptedTransport script, final int perPage, final int maxPages) {
        return ClientStacks.assemble(
                        script.transport(),
                        AuthenticationProviders.bearer("token"),
                        "gitlab-test/1.0",
                        GitLabClientConfiguration.builder()
                                .baseUri(BASE)
                                .pagination(PaginationConfiguration.builder()
                                        .perPage(perPage)
                                        .maxPages(maxPages)
                                        .build())
                                .build(),
                        (transport, retry, detector) -> transport)
                .build();
    }
}
