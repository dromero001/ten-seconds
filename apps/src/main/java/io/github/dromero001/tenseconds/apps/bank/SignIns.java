package io.github.dromero001.tenseconds.apps.bank;

import io.github.dromero001.tenseconds.postgres.Database;
import io.github.dromero001.tenseconds.postgres.Session;
import java.time.Instant;
import java.util.List;

/**
 * Every attempt to come in, written down, so that a closed door leaves a trace after a restart. Not the address it came from:
 * there is no proxy in front and it would only be noise.
 */
public final class SignIns {

    public enum Outcome { SIGNED_IN, WRONG_PASSWORD, DOOR_CLOSED }

    public record Attempt(String username, Instant at, Outcome outcome) {
    }

    private final Database database;

    SignIns(Database database) {
        this.database = database;
    }

    void record(String username, Outcome outcome) {
        database.transaction(s -> {
            s.one("insert into sign_in (username, outcome) values (?, ?)", username, outcome.name());
            return true;
        });
    }

    /** The attempts of the last day that did not get in, latest first. */
    List<Attempt> recentFailures(Session s, int atMost) {
        return s.list("select username, at, outcome from sign_in where outcome <> 'SIGNED_IN' and at > now() - interval '1 day' order by id desc limit ?",
                row -> new Attempt(row.getString("username"), Session.instant(row, "at"), Outcome.valueOf(row.getString("outcome"))), atMost);
    }
}
