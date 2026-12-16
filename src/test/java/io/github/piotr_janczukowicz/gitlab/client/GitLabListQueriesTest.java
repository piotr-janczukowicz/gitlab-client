package io.github.piotr_janczukowicz.gitlab.client;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.piotr_janczukowicz.gitlab.pagination.GitLabKeysetRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageNumberRequest;
import io.github.piotr_janczukowicz.gitlab.pagination.GitLabPageRequest;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

@UnitTest
class GitLabListQueriesTest {

    @Test
    void addQuery_shouldAddThePage_whenTheRequestNamesOne() {
        final Map<String, String> query = new LinkedHashMap<>();

        GitLabListQueries.INSTANCE.addQuery(GitLabPageNumberRequest.of(5, 20), query);

        assertThat(query).containsExactly(Map.entry("page", "5"));
    }

    @Test
    void addQuery_shouldAddKeysetParameters_whenTheRequestIsKeyset() {
        final Map<String, String> query = new LinkedHashMap<>();

        GitLabListQueries.INSTANCE.addQuery(GitLabKeysetRequest.of("id", "asc"), query);

        assertThat(query)
                .containsExactly(
                        Map.entry("pagination", "keyset"), Map.entry("order_by", "id"), Map.entry("sort", "asc"));
    }

    @Test
    void addQuery_shouldAddNothing_whenTheRequestIsNone() {
        final Map<String, String> query = new LinkedHashMap<>();

        GitLabListQueries.INSTANCE.addQuery(GitLabPageRequest.none(), query);

        assertThat(query).isEmpty();
    }

    @Test
    void firstPage_shouldBeThePageNumber_whenTheRequestNamesOne() {
        final int page = GitLabListQueries.INSTANCE.firstPage(GitLabPageNumberRequest.of(5, 20));

        assertThat(page).isEqualTo(5);
    }

    @Test
    void pageSize_shouldBeEmpty_whenTheRequestNamesNone() {
        final OptionalInt size = GitLabListQueries.INSTANCE.pageSize(GitLabPageRequest.none());

        assertThat(size).isEmpty();
    }
}
