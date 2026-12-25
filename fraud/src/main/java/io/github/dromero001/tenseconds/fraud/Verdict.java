package io.github.dromero001.tenseconds.fraud;

public enum Verdict {
    ALLOW,
    /** The customer reads why and decides. */
    WARN,
    /** It does not go out, whatever the customer says. */
    STOP
}
