package io.github.piotr_janczukowicz.gitlab.client;

import static io.github.piotr_janczukowicz.http.HttpMethod.GET;
import static io.github.piotr_janczukowicz.http.HttpMethod.POST;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabApiException;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabValidationError;
import io.github.piotr_janczukowicz.gitlab.client.exception.GitLabValidationException;
import io.github.piotr_janczukowicz.http.client.HttpCall;
import io.github.piotr_janczukowicz.testsupport.client.AbstractErrorMappingIntegrationTest;
import io.github.piotr_janczukowicz.testsupport.client.WireVendor;
import java.util.List;
import org.junit.jupiter.api.Test;

class GitLabClientErrorMappingIntegrationTest extends AbstractErrorMappingIntegrationTest<GitLabClient> {

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
    }

    @Test
    void send_shouldThrowValidationWithTheFieldErrors_whenServerAnswersWith400AndAFieldMap() {
        stub(POST, "/users", json(400, "{\"message\":{\"bio\":[\"is too long (maximum is 255 characters)\"]}}"));

        final Throwable thrown = catchThrowable(() -> GitLabCaller.of(client()).send(HttpCall.post("/users")));

        assertThat(thrown)
                .isInstanceOfSatisfying(
                        GitLabValidationException.class,
                        validation -> assertThat(validation.errors())
                                .containsExactly(new GitLabValidationError(
                                        "bio", List.of("is too long (maximum is 255 characters)"))));
    }

    @Test
    void send_shouldThrowAGenericException_whenServerAnswers400WithAStringMessage() {
        stub(POST, "/issues", json(400, "{\"message\":\"400 (Bad request) \\\"title\\\" not given\"}"));

        final Throwable thrown = catchThrowable(() -> GitLabCaller.of(client()).send(HttpCall.post("/issues")));

        assertSoftly(softly -> {
            softly.assertThat(thrown.getClass()).isEqualTo(GitLabApiException.class);
            softly.assertThat(thrown).hasMessage("400 (Bad request) \"title\" not given");
        });
    }

    @Test
    void send_shouldKeepTheStatusInTheMessageOfAProxyPage_whenServerAnswers502WithHtml() {
        stub(GET, "/projects", status502Html());

        final Throwable thrown = catchThrowable(() -> GitLabCaller.of(client()).send(HttpCall.get("/projects")));

        assertThat(thrown)
                .isExactlyInstanceOf(GitLabApiException.class)
                .hasMessage("GitLab API request failed with HTTP 502");
    }

    private static io.github.piotr_janczukowicz.test.http.StubHttpServer.StubResponse status502Html() {
        return io.github.piotr_janczukowicz.test.http.StubHttpServer.status(502)
                .body("<html>502 Bad Gateway</html>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
}
