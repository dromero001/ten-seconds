package io.github.dromero001.tenseconds.apps.bank;

import io.github.dromero001.tenseconds.apps.HttpSender;
import io.github.dromero001.tenseconds.apps.bank.PayeeVerifier.Answer;
import io.github.dromero001.tenseconds.apps.bank.PayeeVerifier.Question;
import io.github.dromero001.tenseconds.bank.Bank;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.iso20022.InvalidMessageException;
import io.github.dromero001.tenseconds.iso20022.Iso20022Codec;
import io.github.dromero001.tenseconds.iso20022.WireMessage;
import io.github.dromero001.tenseconds.protocol.Envelope;
import java.time.Clock;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** What other banks and the clearing system can ask of us. */
@RestController
class InterbankController {

    /** Enough for every customer of the other bank who pays one of ours in an hour; too few to find out who owns each account. */
    static final int QUESTIONS_AN_HOUR_PER_ACCOUNT = 100;

    private final Bank bank;
    private final Iso20022Codec codec;
    private final BankApplication.Settings settings;
    private final Pace<Iban> questionsAboutEachAccount;

    InterbankController(Bank bank, Iso20022Codec codec, BankApplication.Settings settings, Clock clock) {
        this.bank = bank;
        this.codec = codec;
        this.settings = settings;
        this.questionsAboutEachAccount = new Pace<>(clock, QUESTIONS_AN_HOUR_PER_ACCOUNT, Duration.ofHours(1));
    }

    @PostMapping(path = HttpSender.PATH, consumes = "application/xml")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void receive(@RequestHeader(HttpSender.ROLE) WireMessage.Role role, @RequestBody String xml) {
        Envelope envelope = codec.read(new WireMessage(role, xml));
        if (!envelope.to().equals(settings.id()) || !envelope.from().equals(Envelope.CLEARING)) {
            throw new IllegalArgumentException("not for us, or not from the clearing system");
        }
        bank.receive(envelope.message());
    }

    /**
     * Whoever asks too often about one of our accounts is told nothing: the asking bank limits its customers, and we do not know who is
     * behind the asking bank, so we limit the account asked about too.
     */
    @PostMapping("/interbank/verifications")
    Answer verify(@RequestBody Question question) {
        Iban iban = Iban.parse(String.valueOf(question.iban())).orElseThrow(() -> new IllegalArgumentException("not an IBAN"));
        if (question.name() == null) {
            throw new IllegalArgumentException("no name");
        }
        if (!questionsAboutEachAccount.allows(iban)) {
            throw new TooManyQuestionsException();
        }
        return Answer.of(bank.verifyPayee(iban, question.name()));
    }

    static final class TooManyQuestionsException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    @ExceptionHandler(TooManyQuestionsException.class)
    @ResponseStatus(HttpStatus.TOO_MANY_REQUESTS)
    void tooMany() {
    }

    @ExceptionHandler({InvalidMessageException.class, IllegalArgumentException.class})
    ProblemDetail notUnderstood(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, String.valueOf(e.getMessage()));
    }
}
