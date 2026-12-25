package io.github.dromero001.tenseconds.apps.bank;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.dromero001.tenseconds.apps.bank.OneTimeCodes.Answer;
import io.github.dromero001.tenseconds.apps.bank.OneTimeCodes.Code;
import io.github.dromero001.tenseconds.apps.bank.OneTimeCodes.Subject;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("One-time codes and passwords (Regulation (EU) 2018/389)")
class OneTimeCodesTest {

    private static final Iban ANE = Iban.withCheckDigits("ES", "90010000000000000001");
    private static final Iban JON = Iban.withCheckDigits("ES", "90020000000000000001");
    private static final Iban MIREN = Iban.withCheckDigits("ES", "90020000000000000002");
    private static final Subject SUBJECT = new Subject("ane", ANE, JON, "Jon", Money.ofCents(100));
    private static final UUID ORDER = UUID.randomUUID();

    private Instant now = Instant.parse("2026-12-25T10:00:00Z");
    private final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now;
        }
    };
    private final OneTimeCodes codes = new OneTimeCodes(clock);

    private static String wrong(Code code) {
        return code.digits().equals("000000") ? "000001" : "000000";
    }

    @Test
    @DisplayName("article 5.1: the code is good only for that payer, that payee and that amount")
    void linkedToThePayment() {
        Code code = codes.issue(SUBJECT);
        for (Subject other : new Subject[] {new Subject("ane", ANE, MIREN, "Jon", Money.ofCents(100)),
                new Subject("ane", ANE, JON, "Jon", Money.ofCents(101)), new Subject("ane", ANE, JON, "Jone", Money.ofCents(100)),
                new Subject("mikel", ANE, JON, "Jon", Money.ofCents(100)), new Subject("ane", MIREN, JON, "Jon", Money.ofCents(100))}) {
            assertThat(codes.check(code.id(), code.digits(), other, ORDER)).isEqualTo(Answer.NO_LONGER_GOOD);
        }
        assertThat(codes.check(code.id(), code.digits(), SUBJECT, ORDER)).isEqualTo(Answer.RIGHT);
    }

    @Test
    @DisplayName("article 4.1: one code, one payment; that same payment can be sent again")
    void onlyOnce() {
        Code code = codes.issue(SUBJECT);
        assertThat(codes.check(code.id(), code.digits(), SUBJECT, ORDER)).isEqualTo(Answer.RIGHT);
        assertThat(codes.check(code.id(), code.digits(), SUBJECT, ORDER)).isEqualTo(Answer.RIGHT);
        assertThat(codes.check(code.id(), code.digits(), SUBJECT, UUID.randomUUID())).isEqualTo(Answer.NO_LONGER_GOOD);
    }

    @Test
    @DisplayName("after three wrong tries, or five minutes, not even the right code is good")
    void runsOut() {
        Code code = codes.issue(SUBJECT);
        for (int i = 0; i < OneTimeCodes.TRIES; i++) {
            assertThat(codes.check(code.id(), wrong(code), SUBJECT, ORDER)).isEqualTo(Answer.WRONG);
        }
        assertThat(codes.check(code.id(), code.digits(), SUBJECT, ORDER)).isEqualTo(Answer.NO_LONGER_GOOD);
        Code late = codes.issue(SUBJECT);
        now = now.plus(OneTimeCodes.GOOD_FOR);
        assertThat(codes.check(late.id(), late.digits(), SUBJECT, ORDER)).isEqualTo(Answer.NO_LONGER_GOOD);
    }

    @Test
    @DisplayName("article 4.3 b: five wrong passwords in a row close the door for a quarter of an hour, to that person only")
    void wrongPasswords() {
        SignInAttempts attempts = new SignInAttempts(clock);
        for (int i = 0; i < 4; i++) {
            attempts.failed("ane");
        }
        attempts.succeeded("ane");
        for (int i = 0; i < 4; i++) {
            attempts.failed("ane");
        }
        assertThat(attempts.closed("ane")).isFalse();
        attempts.failed("ane");
        assertThat(attempts.closed("ane")).isTrue();
        assertThat(attempts.closed("jon")).isFalse();
        now = now.plus(SignInAttempts.CLOSED_FOR);
        assertThat(attempts.closed("ane")).isFalse();
    }

    @Test
    @DisplayName("the quarter of an hour counts from the fifth wrong password, not from the first")
    void closedForAWholeQuarterOfAnHour() {
        SignInAttempts attempts = new SignInAttempts(clock);
        for (int i = 0; i < 4; i++) {
            attempts.failed("ane");
        }
        now = now.plus(Duration.ofMinutes(14));
        attempts.failed("ane");
        assertThat(attempts.closed("ane")).isTrue();
        now = now.plus(Duration.ofMinutes(14));
        assertThat(attempts.closed("ane")).as("28 minutes after the first, 14 after the fifth").isTrue();
        now = now.plus(Duration.ofMinutes(1));
        assertThat(attempts.closed("ane")).isFalse();
        attempts.failed("ane");
        assertThat(attempts.closed("ane")).as("the count starts again when the door reopens").isFalse();
    }
}
