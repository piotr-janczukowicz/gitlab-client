package io.github.piotr_janczukowicz.gitlab.client;

import io.github.piotr_janczukowicz.testsupport.client.AbstractRedirectIntegrationTest;
import io.github.piotr_janczukowicz.testsupport.client.WireVendor;

class GitLabClientRedirectIntegrationTest extends AbstractRedirectIntegrationTest<GitLabClient> {

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
    }
}
