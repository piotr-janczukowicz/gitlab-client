package io.github.piotr_janczukowicz.gitlab.client;

import io.github.piotr_janczukowicz.http.testsupport.AbstractConditionalCacheIntegrationTest;
import io.github.piotr_janczukowicz.http.testsupport.WireVendor;

class GitLabClientConditionalCacheIntegrationTest extends AbstractConditionalCacheIntegrationTest<GitLabClient> {

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
    }
}
