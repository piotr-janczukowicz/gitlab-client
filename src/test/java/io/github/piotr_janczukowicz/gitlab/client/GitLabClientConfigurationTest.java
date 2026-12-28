package io.github.piotr_janczukowicz.gitlab.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import io.github.piotr_janczukowicz.http.HttpHeaders;
import io.github.piotr_janczukowicz.http.transport.RetryConfiguration;
import io.github.piotr_janczukowicz.testsupport.UnitTest;
import java.net.URI;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@UnitTest
class GitLabClientConfigurationTest {

    private static final String GITLAB_COM_TIER_MESSAGE =
            "a tier cannot be set for gitlab.com: a gitlab.com subscription belongs to a top-level group, so one token "
                    + "can reach groups of different tiers; set a tier only for a self-managed or Dedicated instance";

    private static final URI SELF_MANAGED_ROOT = URI.create("https://gitlab.example.test");

    @Test
    void defaults_shouldTargetGitLabCom_whenNothingIsSet() {
        final GitLabClientConfiguration configuration = GitLabClientConfiguration.defaults();

        assertSoftly(softly -> {
            softly.assertThat(configuration.settings().baseUri()).isEqualTo(URI.create("https://gitlab.com"));
            softly.assertThat(configuration.settings().transport().maxConcurrentRequests())
                    .isEqualTo(100);
            softly.assertThat(configuration.settings().mutationInterval()).isEqualTo(Duration.ZERO);
            softly.assertThat(configuration.flavor()).isNull();
            softly.assertThat(configuration.tier()).isNull();
            softly.assertThat(configuration.rateLimitListener()).isNull();
        });
    }

    @Test
    void builder_shouldKeepBothSettings_whenSettingsIsCalledTwice() {
        final RetryConfiguration retry =
                RetryConfiguration.builder().maxIoAttempts(5).build();

        final GitLabClientConfiguration configuration = GitLabClientConfiguration.builder()
                .settings(s -> s.baseUri(SELF_MANAGED_ROOT))
                .settings(s -> s.retry(retry))
                .build();

        assertSoftly(softly -> {
            softly.assertThat(configuration.settings().baseUri()).isEqualTo(SELF_MANAGED_ROOT);
            softly.assertThat(configuration.settings().retry()).isSameAs(retry);
        });
    }

    @Test
    void settings_shouldRefuse_whenTheCustomiserIsNull() {
        final GitLabClientConfiguration.Builder builder = GitLabClientConfiguration.builder();

        final Throwable thrown = catchThrowable(() -> builder.settings(null));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("customiser");
    }

    @Test
    void settings_shouldRefuse_whenTheCustomiserReturnsNull() {
        final GitLabClientConfiguration.Builder builder = GitLabClientConfiguration.builder();

        final Throwable thrown = catchThrowable(() -> builder.settings(s -> null));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("customised settings");
    }

    @Test
    void constructor_shouldRefuse_whenTheSettingsAreNull() {
        final Throwable thrown = catchThrowable(() -> new GitLabClientConfiguration(null, null, null, null));

        assertThat(thrown).isInstanceOf(NullPointerException.class).hasMessageContaining("settings");
    }

    @Test
    void builder_shouldKeepTheBaseUriAsGiven_whenItEndsInApiV4() {
        final URI root = URI.create("https://example.test/gitlab/api/v4");

        final GitLabClientConfiguration configuration = GitLabClientConfiguration.builder()
                .settings(s -> s.baseUri(root))
                .build();

        assertThat(configuration.settings().baseUri()).isEqualTo(root);
    }

    @Test
    void transport_shouldCustomiseCoreDefaults_whenACustomiserIsGiven() {
        final GitLabClientConfiguration configuration = GitLabClientConfiguration.builder()
                .settings(s -> s.transport(t -> t.maxSlotWait(Duration.ofSeconds(5))))
                .build();

        assertSoftly(softly -> {
            softly.assertThat(configuration.settings().transport().maxConcurrentRequests())
                    .isEqualTo(100);
            softly.assertThat(configuration.settings().transport().maxSlotWait())
                    .isEqualTo(Duration.ofSeconds(5));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"Authorization", "PRIVATE-TOKEN", "JOB-TOKEN"})
    void build_shouldRefuseACredentialHeader_whenDefaultHeadersSetIt(final String name) {
        final GitLabClientConfiguration.Builder builder = GitLabClientConfiguration.builder()
                .settings(s -> s.defaultHeaders(HttpHeaders.of(name, "secret-value")));

        final Throwable thrown = catchThrowable(builder::build);

        assertThat(thrown)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("defaultHeaders must not set " + name
                        + ": the credentials come from the authentication provider, such as "
                        + "GitLabAuthenticationProviders.personalToken");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void build_shouldRefuseATier_whenTheFlavorIsGitLabCom(final boolean isFlavorSet) {
        final GitLabClientConfiguration.Builder builder = GitLabClientConfiguration.builder()
                .flavor(isFlavorSet ? GitLabFlavor.GITLAB_COM : null)
                .tier(GitLabTier.PREMIUM);

        final Throwable thrown = catchThrowable(builder::build);

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessage(GITLAB_COM_TIER_MESSAGE);
    }

    @Test
    void build_shouldAcceptATier_whenTheFlavorIsSelfManaged() {
        final GitLabClientConfiguration configuration = GitLabClientConfiguration.builder()
                .settings(s -> s.baseUri(SELF_MANAGED_ROOT))
                .flavor(GitLabFlavor.SELF_MANAGED)
                .tier(GitLabTier.ULTIMATE)
                .build();

        assertSoftly(softly -> {
            softly.assertThat(configuration.flavor()).isEqualTo(GitLabFlavor.SELF_MANAGED);
            softly.assertThat(configuration.tier()).isEqualTo(GitLabTier.ULTIMATE);
        });
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://gitlab.com?private_token=secret",
                "https://gitlab.com#fragment",
                "https://user:secret@gitlab.com",
                "/gitlab",
                "ftp://gitlab.com",
                "https://my_host.example"
            })
    void build_shouldRefuseTheBaseUri_whenItIsNotAnInstanceRoot(final String root) {
        final GitLabClientConfiguration.Builder builder =
                GitLabClientConfiguration.builder().settings(s -> s.baseUri(URI.create(root)));

        final Throwable thrown = catchThrowable(builder::build);

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining("secret");
    }

    @Test
    void constructor_shouldRefuseUserAgentBeforeCredentials_whenBothAreSet() {
        final GitLabClientConfiguration.Builder builder = GitLabClientConfiguration.builder()
                .settings(s -> s.defaultHeaders(HttpHeaders.of("User-Agent", "other/1.0", "PRIVATE-TOKEN", "secret")));

        final Throwable thrown = catchThrowable(builder::build);

        assertThat(thrown).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("User-Agent");
    }
}
