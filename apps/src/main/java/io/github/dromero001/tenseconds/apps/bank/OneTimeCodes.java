package io.github.dromero001.tenseconds.apps.bank;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One-time codes, each good only for one payer, one payee and one amount: change any of them and it is worth nothing (dynamic
 * linking, Regulation (EU) 2018/389, article 5). A real bank would send the code to the customer's phone together with the amount and
 * the payee; here it is shown on the page. Not to be confused with the confirmation, which is the payee's bank's answer.
 */
final class OneTimeCodes {

    static final Duration GOOD_FOR = Duration.ofMinutes(5);
    static final int TRIES = 3;

    record Subject(String username, Iban payer, Iban payee, String payeeName, Money amount) {
    }

    record Code(UUID id, String digits, Instant until) {
    }

    enum Answer { RIGHT, WRONG, NO_LONGER_GOOD }

    private record Pending(Subject subject, Code code, int wrong, UUID usedFor) {
    }

    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

    OneTimeCodes(Clock clock) {
        this.clock = clock;
    }

    Code issue(Subject subject) {
        Instant now = clock.instant();
        pending.values().removeIf(p -> !p.code().until().isAfter(now));
        Code code = new Code(UUID.randomUUID(), String.format("%06d", random.nextInt(1_000_000)), now.plus(GOOD_FOR));
        pending.put(code.id(), new Pending(subject, code, 0, null));
        return code;
    }

    /** @param order the key of the payment. A code confirms one, but as many times as that one has to be sent again. */
    Answer check(UUID id, String digits, Subject subject, UUID order) {
        Answer[] answer = {Answer.NO_LONGER_GOOD};
        pending.computeIfPresent(id, (_, p) -> {
            if (!p.code().until().isAfter(clock.instant()) || !p.subject().equals(subject)
                    || p.usedFor() != null && !p.usedFor().equals(order)) {
                return p;
            }
            if (p.code().digits().equals(digits)) {
                answer[0] = Answer.RIGHT;
                return new Pending(p.subject(), p.code(), p.wrong(), order);
            }
            answer[0] = Answer.WRONG;
            return p.wrong() + 1 >= TRIES ? null : new Pending(p.subject(), p.code(), p.wrong() + 1, p.usedFor());
        });
        return answer[0];
    }
}
