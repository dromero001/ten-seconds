package io.github.dromero001.tenseconds.postgres;

import java.sql.SQLException;

public final class DatabaseException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    DatabaseException(SQLException cause) {
        super(cause);
    }

    String sqlState() {
        return String.valueOf(((SQLException) getCause()).getSQLState());
    }
}
