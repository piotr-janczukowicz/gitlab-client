package io.github.piotr_janczukowicz.gitlab.client;

import io.github.piotr_janczukowicz.http.testsupport.AbstractConcurrencyIntegrationTest;
import io.github.piotr_janczukowicz.http.testsupport.WireVendor;

class GitLabClientConcurrencyIntegrationTest extends AbstractConcurrencyIntegrationTest<GitLabClient> {

    record Thing(String name) {}

    @Override
    protected WireVendor<GitLabClient> vendor() {
        return GitLabWireVendor.INSTANCE;
    }
}
