package io.github.dromero001.tenseconds.apps.bank;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.postgres.Database;
import io.github.dromero001.tenseconds.postgres.Session;
import java.util.List;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Who can come in, and to which accounts. */
class People {

    enum Role { CUSTOMER, OPERATOR }

    record Person(String username, String passwordHash, String name, Role role) {
    }

    private final Database database;
    private final PasswordEncoder passwords;

    People(Database database, PasswordEncoder passwords) {
        this.database = database;
        this.passwords = passwords;
    }

    Optional<Person> find(String username) {
        return database.transaction(s -> find(s, username));
    }

    Optional<Person> find(Session s, String username) {
        return s.first("select * from person where username = ?", row -> new Person(row.getString("username"),
                row.getString("password_hash"), row.getString("name"), Role.valueOf(row.getString("role"))), username);
    }

    void add(Session s, String username, String password, String name, Role role, List<Iban> accounts) {
        s.one("insert into person (username, password_hash, name, role) values (?, ?, ?, ?)", username, passwords.encode(password), name,
                role.name());
        accounts.forEach(iban -> s.one("insert into person_account (username, iban) values (?, ?)", username, iban.value()));
    }

    boolean owns(String username, Iban iban) {
        return database.transaction(s -> s.first("select 1 from person_account where username = ? and iban = ?", row -> true, username,
                iban.value())).isPresent();
    }
}
