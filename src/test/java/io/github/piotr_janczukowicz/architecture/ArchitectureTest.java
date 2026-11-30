package io.github.piotr_janczukowicz.architecture;

import io.github.piotr_janczukowicz.testsupport.UnitTest;
import io.github.piotr_janczukowicz.testsupport.architecture.AbstractClientArchitectureTest;

@UnitTest
class ArchitectureTest extends AbstractClientArchitectureTest {

    @Override
    protected String servicePackage() {
        return ROOT + ".gitlab";
    }

    @Override
    protected String jsonCodecsClass() {
        return ROOT + ".gitlab.json.GitLabJsonCodecs";
    }
}
