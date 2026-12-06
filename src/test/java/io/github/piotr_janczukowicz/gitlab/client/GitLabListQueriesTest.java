package io.github.piotr_janczukowicz.gitlab.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.gitlab.pagination.GitLabKeysetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageNumberRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequestKind;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.pagination.PaginationConfiguration;
import io.github.piotr_janczukowicz.pagination.internal.PageQuery;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.lang.reflect.Constructor;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;

@UnitTest
class GitLabListQueriesTest {

    @Test
    void constructor_shouldRejectInstantiation_whenCalledViaReflection() throws Exception {
        final Constructor<GitLabListQueries> constructor = GitLabListQueries.class.getDeclaredConstructor();
        constructor.setAccessible(true);

        final Throwable thrown = catchThrowable(constructor::newInstance);

        assertThat(thrown).hasCauseInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void queryOf_shouldStartAtThePageOfTheRequest_whenTheRequestIsAPageNumberRequest() {
        final PageQuery query = GitLabListQueries.queryOf(GitLabPageNumberRequest.of(5, 20));

        assertSoftly(softly -> {
            softly.assertThat(query.firstPage()).isEqualTo(5);
            softly.assertThat(query.parameters()).containsEntry("page", "5");
            softly.assertThat(query.perPage()).isEqualTo(OptionalInt.of(20));
            softly.assertThat(query.isNone()).isFalse();
        });
    }

    @Test
    void queryOf_shouldStartAtThePageOne_whenTheRequestNamesNoPage() {
        final PageQuery query = GitLabListQueries.queryOf(GitLabKeysetRequest.of("id", "asc"));

        assertThat(query.firstPage()).isEqualTo(1);
    }

    @Test
    void queryOf_shouldMarkTheQueryNone_whenTheRequestAsksForNoPaging() {
        final PageQuery query = GitLabListQueries.queryOf(GitLabPageRequest.none());

        assertSoftly(softly -> {
            softly.assertThat(query.isNone()).isTrue();
            softly.assertThat(query.parameters()).isEmpty();
        });
    }

    @Test
    void queryOf_shouldThrowNullPointerException_whenTheRequestIsNull() {
        final Throwable thrown = catchThrowable(() -> GitLabListQueries.queryOf(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("request");
    }

    @Test
    void pageParameters_shouldAddThePageAndItsSize_whenTheKindIsAccepted() {
        final HttpCall call = GitLabListQueries.pageParameters(
                HttpCall.get("/projects"),
                GitLabPageNumberRequest.of(2, 30),
                Set.of(GitLabPageRequestKind.PAGE),
                PaginationConfiguration.defaults());

        assertThat(call.query()).isEqualTo(Map.of("page", List.of("2"), "per_page", List.of("30")));
    }

    @Test
    void pageParameters_shouldCheckTheCallBeforeTheKind_whenBothAreWrong() {
        final Set<GitLabPageRequestKind> kinds = Set.of(GitLabPageRequestKind.PAGE);
        final PaginationConfiguration pagination = PaginationConfiguration.defaults();
        final GitLabPageRequest request = GitLabKeysetRequest.of("id", "asc");

        final Throwable thrown =
                catchThrowable(() -> GitLabListQueries.pageParameters(null, request, kinds, pagination));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("call");
    }

    @Test
    void pageParameters_shouldAddTheKeysetParametersInOrder_whenTheRequestIsKeyset() {
        final HttpCall call = GitLabListQueries.pageParameters(
                HttpCall.get("/projects"),
                GitLabKeysetRequest.of("id", "asc"),
                Set.of(GitLabPageRequestKind.KEYSET),
                PaginationConfiguration.defaults());

        assertThat(call.query().keySet()).containsExactly("pagination", "order_by", "sort", "per_page");
    }

    @Test
    void pageParameters_shouldAddNothing_whenTheRequestAsksForNoPaging() {
        final HttpCall call = GitLabListQueries.pageParameters(
                HttpCall.get("/projects"),
                GitLabPageRequest.none(),
                Set.of(GitLabPageRequestKind.PAGE),
                PaginationConfiguration.defaults());

        assertThat(call.query()).isEmpty();
    }
}
