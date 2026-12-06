package io.github.piotr_janczukowicz.gitlab.client;

import io.github.piotr_janczukowicz.testsupport.client.AbstractConditionalCacheIntegrationTest;
import io.github.piotr_janczukowicz.testsupport.client.WireVendor;

class GitLabClientConditionalCacheIntegrationTest extends AbstractConditionalCacheIntegrationTest<GitLabClient> {

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
    }
}
