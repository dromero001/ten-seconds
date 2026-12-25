package io.github.dromero001.tenseconds.apps.bank;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.dromero001.tenseconds.bank.CustomerAccount;
import io.github.dromero001.tenseconds.domain.LedgerAccount;
import io.github.dromero001.tenseconds.iso20022.Iso20022Codec;
import io.github.dromero001.tenseconds.postgres.Database;
import io.github.dromero001.tenseconds.postgres.PostgresBank;
import io.github.dromero001.tenseconds.postgres.TestDatabase;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@DisplayName("The invented people of the demonstration")
class DemoDataTest {

    private final Database database = Database.ofBank(TestDatabase.empty());
    private final PostgresBank store = new PostgresBank(database, new Iso20022Codec(Clock.systemUTC()));
    private final People people = new People(database, new BCryptPasswordEncoder(4));

    private long balance(CustomerAccount account) {
        return store.run(data -> data.balance(LedgerAccount.of(account.iban()))).cents();
    }

    @Test
    @DisplayName("are opened once, however many times the bank starts")
    void onlyOnce() {
        DemoData.openAccounts(database, store, people, "9001");
        DemoData.openAccounts(database, store, people, "9001");
        for (CustomerAccount account : List.of(DemoData.all().get(0), DemoData.all().get(1))) {
            assertThat(balance(account)).isEqualTo(250_000);
        }
        assertThat(people.find("ane")).isPresent();
        assertThat(people.find("operations")).isPresent();
        assertThat(people.find("jon")).as("the other bank's customer").isEmpty();
    }

    @Test
    @DisplayName("a start that was cut short is completed by the next one, without opening anything twice")
    void halfDone() {
        CustomerAccount ane = DemoData.all().getFirst();
        store.open(ane);
        DemoData.openAccounts(database, store, people, "9001");
        assertThat(balance(ane)).isEqualTo(250_000);
        assertThat(people.owns("ane", ane.iban())).isTrue();
    }
}
