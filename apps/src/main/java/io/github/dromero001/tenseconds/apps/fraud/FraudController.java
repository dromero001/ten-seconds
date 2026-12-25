package io.github.dromero001.tenseconds.apps.fraud;

import io.github.dromero001.tenseconds.apps.FraudMessages.Answer;
import io.github.dromero001.tenseconds.apps.FraudMessages.Event;
import io.github.dromero001.tenseconds.apps.FraudMessages.Question;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.fraud.Candidate;
import io.github.dromero001.tenseconds.fraud.Decision;
import io.github.dromero001.tenseconds.fraud.FraudCheck;
import io.github.dromero001.tenseconds.postgres.PostgresFraud;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

@RestController
class FraudController {

    /** For the demonstration: whether to stop answering, as if we were down. */
    record Silence(boolean silent) {
    }

    private final FraudCheck check;
    private final PostgresFraud store;
    private final JsonMapper json;
    private volatile Silence silence = new Silence(false);

    FraudController(FraudCheck check, PostgresFraud store, JsonMapper json) {
        this.check = check;
        this.store = store;
        this.json = json;
    }

    @PostMapping("/checks")
    Answer check(@RequestBody Question q) throws InterruptedException {
        if (silence.silent()) {
            Thread.sleep(5_000);
        }
        if (q.order() == null || q.order().isBlank()) {
            throw new IllegalArgumentException("a question needs the key of its order");
        }
        Decision decision = check.check(new Candidate(q.order(), new Iban(q.payer()), new Iban(q.payee()), Money.ofCents(q.amountInCents()),
                Money.ofCents(q.balanceInCents()), q.nameCheck(), Optional.ofNullable(q.acceptedWarning()), q.recentPayments()));
        return new Answer(decision.id(), decision.verdict(), decision.assessment().reasons());
    }

    @KafkaListener(topics = "${fraud.topic}")
    void learn(String event) {
        store.learn(json.readValue(event, Event.class).toDomain());
    }

    @GetMapping("/api/silence")
    Silence silence() {
        return silence;
    }

    @PutMapping("/api/silence")
    Silence silence(@RequestBody Silence wanted) {
        silence = wanted;
        return wanted;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail notUnderstood(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, String.valueOf(e.getMessage()));
    }
}
