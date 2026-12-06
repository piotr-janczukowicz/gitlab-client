package io.github.piotr_janczukowicz.test;

import java.net.URI;
import java.util.stream.Stream;

public final class TestHosts {

    public static final URI GITLAB = URI.create("https://gitlab.com/");

    public static final URI SELF_MANAGED = URI.create("https://gitlab.example.test/");

    public static final URI SELF_MANAGED_SUBPATH = URI.create("https://host.example.test/gitlab/");

    private TestHosts() {
        throw new UnsupportedOperationException("Utility class");
    }

    public static Stream<URI> apiBases() {
        return Stream.of(GITLAB, SELF_MANAGED, SELF_MANAGED_SUBPATH);
    }
}
