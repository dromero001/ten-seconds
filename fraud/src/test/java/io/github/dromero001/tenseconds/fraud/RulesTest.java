package io.github.dromero001.tenseconds.fraud;

import static io.github.dromero001.tenseconds.fraud.Reason.HIGH_AMOUNT_TO_NEW_PAYEE;
import static io.github.dromero001.tenseconds.fraud.Reason.MANY_PAYMENTS;
import static io.github.dromero001.tenseconds.fraud.Reason.MONEY_PASSING_THROUGH;
import static io.github.dromero001.tenseconds.fraud.Reason.MOST_OF_THE_BALANCE;
import static io.github.dromero001.tenseconds.fraud.Reason.NAME_DOES_NOT_MATCH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.dromero001.tenseconds.domain.Money;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("The rules")
class RulesTest {

    private static final Duration A_YEAR = Duration.ofDays(365);

    private static Facts facts(long amount, long balance, NameCheck name, Duration known, int recent, long received, long sent) {
        return facts(amount, balance, name, known, recent, received, sent, 0);
    }

    private static Facts facts(long amount, long balance, NameCheck name, Duration known, int recent, long received, long sent, long sentToPayee) {
        return new Facts(Money.ofCents(amount), Money.ofCents(balance), name, Optional.ofNullable(known), recent,
                Money.ofCents(received), Money.ofCents(sent), Money.ofCents(sentToPayee));
    }

    @Test
    @DisplayName("a high amount in parts: three payments of 400 euros to somebody new in a day, and the third one is noticed")
    void inParts() {
        assertThat(reasons(facts(40_000, 1_000_000, NameCheck.MATCH, null, 0, 0, 0, 0))).isEmpty();
        assertThat(reasons(facts(40_000, 1_000_000, NameCheck.MATCH, null, 0, 0, 40_000, 40_000))).isEmpty();
        assertThat(reasons(facts(40_000, 1_000_000, NameCheck.MATCH, null, 0, 0, 80_000, 80_000))).containsExactly(HIGH_AMOUNT_TO_NEW_PAYEE);
        assertThat(reasons(facts(40_000, 1_000_000, NameCheck.MATCH, null, 0, 0, 80_000, 0))).as("the earlier parts went elsewhere").isEmpty();
        assertThat(reasons(facts(40_000, 1_000_000, NameCheck.MATCH, Duration.ofDays(2), 0, 0, 80_000, 80_000))).as("not new").isEmpty();
    }

    private static List<Reason> reasons(Facts facts) {
        return Rules.CURRENT.assess(facts).reasons();
    }

    @Test
    @DisplayName("an ordinary payment has nothing to explain")
    void ordinary() {
        assertThat(Rules.CURRENT.assess(facts(5_000, 200_000, NameCheck.MATCH, null, 0, 0, 0)))
                .isEqualTo(new Assessment(Verdict.ALLOW, 0, List.of()));
    }

    @Test
    @DisplayName("a high amount counts only for a new payee, who stops being new a day after the first payment")
    void newPayee() {
        assertThat(reasons(facts(100_000, 1_000_000, NameCheck.MATCH, null, 0, 0, 0))).containsExactly(HIGH_AMOUNT_TO_NEW_PAYEE);
        assertThat(reasons(facts(99_999, 1_000_000, NameCheck.MATCH, null, 0, 0, 0))).isEmpty();
        assertThat(reasons(facts(100_000, 1_000_000, NameCheck.MATCH, Duration.ofDays(1).minusSeconds(1), 0, 0, 0)))
                .containsExactly(HIGH_AMOUNT_TO_NEW_PAYEE);
        assertThat(reasons(facts(100_000, 1_000_000, NameCheck.MATCH, Duration.ofDays(1), 0, 0, 0))).isEmpty();
    }

    @Test
    @DisplayName("a name that does not match counts; one that nearly does or could not be checked, does not")
    void name() {
        assertThat(reasons(facts(100, 200_000, NameCheck.NO_MATCH, A_YEAR, 0, 0, 0))).containsExactly(NAME_DOES_NOT_MATCH);
        assertThat(reasons(facts(100, 200_000, NameCheck.CLOSE_MATCH, A_YEAR, 0, 0, 0))).isEmpty();
        assertThat(reasons(facts(100, 200_000, NameCheck.NOT_CHECKED, A_YEAR, 0, 0, 0))).isEmpty();
    }

    @Test
    @DisplayName("the fifth payment in ten minutes is many")
    void many() {
        assertThat(reasons(facts(100, 200_000, NameCheck.MATCH, A_YEAR, 4, 0, 0))).containsExactly(MANY_PAYMENTS);
        assertThat(reasons(facts(100, 200_000, NameCheck.MATCH, A_YEAR, 3, 0, 0))).isEmpty();
    }

    @Test
    @DisplayName("emptying the account counts from 300 euros")
    void balance() {
        assertThat(reasons(facts(80_000, 100_000, NameCheck.MATCH, A_YEAR, 0, 0, 0))).containsExactly(MOST_OF_THE_BALANCE);
        assertThat(reasons(facts(79_999, 100_000, NameCheck.MATCH, A_YEAR, 0, 0, 0))).isEmpty();
        assertThat(reasons(facts(29_999, 29_999, NameCheck.MATCH, A_YEAR, 0, 0, 0))).isEmpty();
    }

    @Test
    @DisplayName("money that came in today and leaves today, all at once or in parts")
    void passingThrough() {
        assertThat(reasons(facts(90_000, 900_000, NameCheck.MATCH, A_YEAR, 0, 100_000, 0))).containsExactly(MONEY_PASSING_THROUGH);
        assertThat(reasons(facts(30_000, 900_000, NameCheck.MATCH, A_YEAR, 0, 100_000, 60_000))).containsExactly(MONEY_PASSING_THROUGH);
        assertThat(reasons(facts(29_999, 900_000, NameCheck.MATCH, A_YEAR, 0, 100_000, 60_000))).isEmpty();
        assertThat(reasons(facts(49_999, 900_000, NameCheck.MATCH, A_YEAR, 0, 49_999, 0))).isEmpty();
    }

    @Test
    @DisplayName("one reason never bothers the customer, two warn and three of the serious ones stop")
    void together() {
        Rules.CURRENT.points().forEach((reason, points) -> assertThat(points).as(reason.name()).isLessThan(Rules.CURRENT.warnAt()));
        assertThat(Rules.CURRENT.assess(facts(200_000, 220_000, NameCheck.MATCH, null, 0, 0, 0)))
                .isEqualTo(new Assessment(Verdict.WARN, 70, List.of(HIGH_AMOUNT_TO_NEW_PAYEE, MOST_OF_THE_BALANCE)));
        assertThat(Rules.CURRENT.assess(facts(200_000, 220_000, NameCheck.NO_MATCH, null, 0, 0, 0)).verdict()).isEqualTo(Verdict.STOP);
    }

    @Test
    @DisplayName("every reason has points, and the warning comes before the stop")
    void sound() {
        Rules r = Rules.CURRENT;
        assertThatThrownBy(() -> new Rules("x", r.highAmount(), r.newPayeeFor(), 4, 80, r.mostFrom(), r.passingFrom(), 90,
                Map.of(MANY_PAYMENTS, 1), 60, 100)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Rules("x", r.highAmount(), r.newPayeeFor(), 4, 80, r.mostFrom(), r.passingFrom(), 90,
                r.points(), 60, 60)).isInstanceOf(IllegalArgumentException.class);
    }
}
