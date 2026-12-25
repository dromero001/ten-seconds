package io.github.dromero001.tenseconds.apps.bank;

import io.github.dromero001.tenseconds.apps.bank.PageController.DemoUser;
import io.github.dromero001.tenseconds.apps.bank.People.Role;
import io.github.dromero001.tenseconds.bank.BankData;
import io.github.dromero001.tenseconds.bank.CustomerAccount;
import io.github.dromero001.tenseconds.domain.Holder;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.JournalEntry;
import io.github.dromero001.tenseconds.domain.JournalEntry.Reason;
import io.github.dromero001.tenseconds.domain.LedgerAccount;
import io.github.dromero001.tenseconds.domain.LedgerAccount.Internal;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.postgres.Database;
import io.github.dromero001.tenseconds.postgres.PostgresBank;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** Invented people with invented money. */
final class DemoData {

    private DemoData() {
    }

    /** Not a secret: the page shows it. */
    static final String PASSWORD = "ten-seconds";
    private static final Map<String, List<String>> USERNAMES = Map.of("9001", List.of("ane", "mikel"), "9002", List.of("jon", "goizalde"));
    private static final DemoUser OPERATOR = new DemoUser("operations", "Operations", Role.OPERATOR);

    static List<CustomerAccount> all() {
        return Stream.concat(
                of("9001", Holder.person("Ane Etxebarria López"), Holder.person("Mikel Agirre Ruiz")),
                of("9002", Holder.person("Jon Goikoetxea Sáez"), Holder.company("Panadería Goizalde S.L."))).toList();
    }

    private static Stream<CustomerAccount> of(String entity, Holder... holders) {
        return IntStream.range(0, holders.length).mapToObj(i -> new CustomerAccount(
                Iban.withCheckDigits("ES", entity + String.format("%016d", i + 1)), List.of(holders[i])));
    }

    static List<DemoUser> usersOf(String entity) {
        List<CustomerAccount> accounts = accountsOf(entity);
        return Stream.concat(IntStream.range(0, accounts.size()).mapToObj(i -> new DemoUser(USERNAMES.get(entity).get(i),
                accounts.get(i).holders().getFirst().name(), Role.CUSTOMER)), Stream.of(OPERATOR)).toList();
    }

    private static List<CustomerAccount> accountsOf(String entity) {
        return all().stream().filter(a -> a.iban().value().startsWith(entity, 4)).toList();
    }

    /**
     * All in one transaction, and only what is missing: a start that was cut short, or two banks starting at once, leaves nobody
     * with an account and no money, or with money and no way in.
     */
    static void openAccounts(Database database, PostgresBank store, People people, String entity) {
        database.transaction(session -> {
            if (people.find(session, OPERATOR.username()).isPresent()) {
                return false;
            }
            BankData data = store.in(session);
            List<CustomerAccount> accounts = accountsOf(entity);
            for (int i = 0; i < accounts.size(); i++) {
                CustomerAccount account = accounts.get(i);
                Iban iban = account.iban();
                if (data.account(iban).isEmpty()) {
                    store.open(session, account);
                }
                if (data.balance(LedgerAccount.of(iban)).equals(Money.ZERO)) {
                    data.append(JournalEntry.move("opening " + iban, Reason.OPENING, Internal.OPENING, LedgerAccount.of(iban), Money.ofCents(250_000)));
                }
                String username = USERNAMES.get(entity).get(i);
                if (people.find(session, username).isEmpty()) {
                    people.add(session, username, PASSWORD, account.holders().getFirst().name(), Role.CUSTOMER, List.of(iban));
                }
            }
            people.add(session, OPERATOR.username(), PASSWORD, OPERATOR.name(), Role.OPERATOR, List.of());
            return true;
        });
    }
}
