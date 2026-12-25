package io.github.dromero001.tenseconds.postgres;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Set;
import java.util.function.Function;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;

/** Runs work in transactions, and again from the start when it lost a race with another one. */
public final class Database {

    /** Two transactions waited for each other: PostgreSQL has undone ours. */
    private static final Set<String> WORTH_ANOTHER_TRY = Set.of("40001", "40P01");
    /** Two transactions created the same thing: only a race for the same order is worth looking again; any other duplicate is a bug. */
    private static final String DUPLICATE = "23505";
    private static final String THE_ONLY_RACE_EXPECTED = "idempotency_key";
    private static final int TRIES = 5;

    private final DataSource source;

    private Database(DataSource source) {
        this.source = source;
    }

    public static Database ofBank(DataSource source) {
        return migrated(source, "classpath:db/bank");
    }

    public static Database ofFraud(DataSource source) {
        return migrated(source, "classpath:db/fraud");
    }

    public static Database ofClearing(DataSource source) {
        return migrated(source, "classpath:db/clearing");
    }

    private static Database migrated(DataSource source, String where) {
        Flyway.configure().dataSource(source).locations(where).load().migrate();
        return new Database(source);
    }

    public <T> T transaction(Function<Session, T> work) {
        for (int attempt = 1; ; attempt++) {
            try {
                return once(work);
            } catch (DatabaseException e) {
                boolean raceForTheSameOrder = DUPLICATE.equals(e.sqlState()) && String.valueOf(e.getMessage()).contains(THE_ONLY_RACE_EXPECTED);
                if (attempt == TRIES || !(WORTH_ANOTHER_TRY.contains(e.sqlState()) || raceForTheSameOrder)) {
                    throw e;
                }
            }
        }
    }

    private <T> T once(Function<Session, T> work) {
        try (Connection connection = source.getConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = work.apply(new Session(connection));
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException | Error e) {
                try {
                    connection.rollback();
                } catch (SQLException alsoFailed) {
                    e.addSuppressed(alsoFailed);
                }
                throw e;
            }
        } catch (SQLException e) {
            throw new DatabaseException(e);
        }
    }
}
