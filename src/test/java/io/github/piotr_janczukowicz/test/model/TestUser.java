package io.github.piotr_janczukowicz.test.model;

public record TestUser(long id, String username) {

    public static final TestUser ALICE = new TestUser(1, "alice");
}
