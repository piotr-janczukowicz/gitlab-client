package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.http.HttpHeaderNames.ETAG;
import static io.github.piotr_janczukowicz.http.HttpHeaderNames.IF_NONE_MATCH;
import static io.github.piotr_janczukowicz.http.HttpMethod.GET;
import static io.github.piotr_janczukowicz.test.http.StubHttpServer.status;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.test.http.StubHttpServer.RecordedRequest;
import io.github.piotr_janczukowicz.testsupport.client.AbstractConditionalCacheIntegrationTest;
import io.github.piotr_janczukowicz.testsupport.client.WireVendor;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class GitLabClientConditionalCacheIntegrationTest extends AbstractConditionalCacheIntegrationTest<GitLabClient> {

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
    }

    @Test
    void fetch_shouldKeepAnEntryPerSudoUser_whenTheCallsImpersonateDifferentUsers() throws Exception {
        stub(
                GET,
                "/user",
                json("{\"name\":\"a\"}").header(ETAG, "\"first\""),
                json("{\"name\":\"b\"}").header(ETAG, "\"second\""),
                status(304).header(ETAG, "\"first\""));
        final GitLabCaller caller = GitLabCaller.of(client());
        final HttpCall alice = HttpCall.get("/user").withHeader("Sudo", "alice");
        final HttpCall bob = HttpCall.get("/user").withHeader("Sudo", "bob");

        caller.fetch(alice, JsonNode.class);
        final JsonNode other = caller.fetch(bob, JsonNode.class);
        final JsonNode own = caller.fetch(alice, JsonNode.class);

        final List<RecordedRequest> sent = requests();
        assertSoftly(softly -> {
            softly.assertThat(sent).hasSize(3);
            softly.assertThat(sent.get(1).header(IF_NONE_MATCH)).isEmpty();
            softly.assertThat(sent.get(2).header(IF_NONE_MATCH)).contains("\"first\"");
            softly.assertThat(other.get("name").asText()).isEqualTo("b");
            softly.assertThat(own.get("name").asText()).isEqualTo("a");
        });
    }
}
