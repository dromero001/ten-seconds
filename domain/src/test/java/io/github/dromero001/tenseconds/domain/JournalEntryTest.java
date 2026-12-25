package io.github.dromero001.tenseconds.domain;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.dromero001.tenseconds.domain.JournalEntry.Reason;
import io.github.dromero001.tenseconds.domain.LedgerAccount.Internal;
import java.util.List;
import org.junit.jupiter.api.Test;

class JournalEntryTest {

    @Test
    void anEntryThatDoesNotBalanceCannotBeCreated() {
        var postings = List.of(new Posting(Internal.OPENING, Money.ofCents(-100)), new Posting(Internal.CLEARING, Money.ofCents(99)));
        assertThatThrownBy(() -> new JournalEntry("x", Reason.OPENING, postings)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anEntryNeedsTwoSides() {
        var postings = List.of(new Posting(Internal.OPENING, Money.ZERO));
        assertThatThrownBy(() -> new JournalEntry("x", Reason.OPENING, postings)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aNegativeAmountCannotTurnAMovementAround() {
        assertThatThrownBy(() -> JournalEntry.move("x", Reason.PAID, Internal.OPENING, Internal.CLEARING, Money.ofCents(-1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
