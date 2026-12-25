package io.github.dromero001.tenseconds.failure;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Supplier;

/** Gives the in-memory stores what a database gives: if the work throws, everything it did is undone. */
final class Undo {

    /** The process dies here, in the middle of a transaction. */
    static final class Crash extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Crash() {
            super("the process died in the middle of a transaction");
        }
    }

    private final Deque<Runnable> steps = new ArrayDeque<>();
    private final Runnable beforeEachWrite;

    Undo(Runnable beforeEachWrite) {
        this.beforeEachWrite = beforeEachWrite;
    }

    void write(Runnable change, Runnable undo) {
        beforeEachWrite.run();
        change.run();
        steps.push(undo);
    }

    <T> T transaction(Supplier<T> work) {
        steps.clear();
        try {
            return work.get();
        } catch (RuntimeException e) {
            steps.forEach(Runnable::run);
            throw e;
        }
    }
}
