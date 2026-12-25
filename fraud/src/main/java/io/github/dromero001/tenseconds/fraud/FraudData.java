package io.github.dromero001.tenseconds.fraud;

/** Port: what one transaction of the fraud check can read and write, the history and the decisions together. */
public interface FraudData extends History, Decisions {
}
