package io.github.piotr_janczukowicz.gitlab.client;

import io.github.piotr_janczukowicz.http.testsupport.AbstractRedirectIntegrationTest;
import io.github.piotr_janczukowicz.http.testsupport.WireVendor;

class GitLabClientRedirectIntegrationTest extends AbstractRedirectIntegrationTest<GitLabClient> {

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
    }
}
