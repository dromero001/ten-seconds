package io.github.dromero001.tenseconds.apps.bank;

import io.github.dromero001.tenseconds.apps.bank.PayeeVerifier.Answer;
import io.github.dromero001.tenseconds.apps.bank.PayeeVerifier.TooManyChecksException;
import io.github.dromero001.tenseconds.bank.Authorisation;
import io.github.dromero001.tenseconds.bank.AuthorisePayment;
import io.github.dromero001.tenseconds.bank.Bank;
import io.github.dromero001.tenseconds.bank.OutgoingPayment;
import io.github.dromero001.tenseconds.bank.Screening;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.postgres.Database;
import io.github.dromero001.tenseconds.postgres.Session;
import java.security.Principal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** What a customer who has signed in can see and do, with their own accounts and no others. */
@RestController
@RequestMapping("/api")
class CustomerController {

    record Account(String iban, String holder, long balanceInCents) {
    }

    /** @param who the name at the other end, if there is one */
    record Movement(long id, Instant at, String reason, long cents, String payment, String who) {
    }

    record Check(String payer, String payee, String name) {
    }

    record CodeRequest(String payer, String payee, String payeeName, long amountInCents) {
    }

    /** @param simulatedCode what a real bank would send to the customer's phone */
    record Code(UUID id, Instant until, String simulatedCode) {
    }

    /** @param acceptedWarning the {@link Warning#decision()} the customer has read, if there was one */
    record Order(String payer, String payee, String payeeName, long amountInCents, UUID codeId, String code, UUID acceptedWarning) {
    }

    /** @param conclusive whether the payment cannot be made at all */
    record Warning(UUID decision, boolean conclusive, List<String> reasons) {
    }

    /**
     * @param paidByTheBank it arrived late, the customer no longer had the money and the bank has paid it for now (ADR 3)
     * @param orderedBy who was signed in when it was ordered
     */
    record Payment(String id, String status, String reason, Instant timeStamp, String payer, String payee, String payeeName,
                   long amountInCents, boolean paidByTheBank, String orderedBy) {
    }

    private static final String PAYMENTS = """
            select p.*, exists (select 1 from journal_entry e where e.payment = p.id and e.reason = 'PAID_LATE_BY_THE_BANK') as by_bank
            from outgoing_payment p join person_account a on a.iban = p.payer and a.username = ?""";
    private static final int PAGE = 20;

    private final Bank bank;
    private final Database database;
    private final PayeeVerifier verifier;
    private final People people;
    private final OneTimeCodes codes;

    CustomerController(Bank bank, Database database, PayeeVerifier verifier, People people, OneTimeCodes codes) {
        this.bank = bank;
        this.database = database;
        this.verifier = verifier;
        this.people = people;
        this.codes = codes;
    }

    @GetMapping("/accounts")
    List<Account> accounts(Principal customer) {
        return database.transaction(s -> s.list("""
                select a.iban, h.name, (select coalesce(sum(cents), 0) from posting where account = a.iban) as cents
                from person_account a join holder h on h.iban = a.iban and h.position = 0 where a.username = ? order by substring(a.iban from 5)""",
                row -> new Account(row.getString("iban"), row.getString("name"), row.getLong("cents")), customer.getName()));
    }

    /** @param before the oldest one already seen, to go on from there */
    @GetMapping("/accounts/{iban}/movements")
    List<Movement> movements(Principal customer, @PathVariable String iban, @RequestParam(defaultValue = Long.MAX_VALUE + "") long before) {
        Iban account = ownIban(customer, iban);
        return database.transaction(s -> s.list("""
                select e.id, e.recorded_at, e.reason, p.cents, e.reference, coalesce(o.payee_name, i.payer_name) as who
                from posting p join journal_entry e on e.id = p.entry_id
                left join outgoing_payment o on o.id = e.payment and e.reason <> 'RECEIVED'
                left join incoming_payment i on i.id = e.payment and e.reason = 'RECEIVED'
                where p.account = ? and e.id < ? order by e.id desc limit ?""",
                row -> new Movement(row.getLong("id"), Session.instant(row, "recorded_at"), row.getString("reason"), row.getLong("cents"),
                        row.getString("reference"), row.getString("who")), account.value(), before, PAGE));
    }

    @PostMapping("/verifications")
    Answer check(Principal customer, @RequestBody Check check) {
        return verifier.verify(ownIban(customer, check.payer()), iban(check.payee()), name(check.name()));
    }

    @PostMapping("/codes")
    Code issueCode(Principal customer, @RequestBody CodeRequest wanted) {
        OneTimeCodes.Code code = codes.issue(new OneTimeCodes.Subject(customer.getName(), ownIban(customer, wanted.payer()),
                iban(wanted.payee()), name(wanted.payeeName()), Money.ofCents(wanted.amountInCents())));
        return new Code(code.id(), code.until(), code.digits());
    }

    @PostMapping("/payments")
    ResponseEntity<Object> pay(Principal customer, @RequestHeader("Idempotency-Key") UUID key, @RequestBody Order order) {
        Iban payer = ownIban(customer, order.payer());
        Iban payee = iban(order.payee());
        String name = name(order.payeeName());
        Money amount = Money.ofCents(order.amountInCents());
        // the same order again, because its answer got lost: the same answer, whatever the code says this time
        Optional<Authorisation> earlier = bank.earlierAnswer(key.toString(), payer, payee, name, amount);
        if (earlier.isPresent()) {
            return answer(customer, earlier.get());
        }
        if (order.codeId() == null) {
            return problem("NOT_CONFIRMED");
        }
        switch (codes.check(order.codeId(), order.code(), new OneTimeCodes.Subject(customer.getName(), payer, payee, name, amount), key)) {
            case WRONG -> {
                return problem("WRONG_CODE");
            }
            case NO_LONGER_GOOD -> {
                return problem("CODE_NO_LONGER_GOOD");
            }
            case RIGHT -> { }
        }
        return answer(customer, bank.authorise(new AuthorisePayment(key.toString(), payer, payee, name, amount, verifier.resultFor(payer, payee, name),
                Optional.ofNullable(order.acceptedWarning()), Optional.of(customer.getName()), Optional.of(order.codeId()))));
    }

    private ResponseEntity<Object> answer(Principal customer, Authorisation authorisation) {
        return switch (authorisation) {
            case Authorisation.Sent(OutgoingPayment payment) ->
                    ResponseEntity.accepted().body(find(customer, payment.order().id().value()).orElseThrow());
            case Authorisation.Held(Screening.Suspicious s) ->
                    ResponseEntity.status(HttpStatus.CONFLICT).body(new Warning(s.decision(), s.conclusive(), s.reasons()));
            case Authorisation.Refused(Authorisation.Why why) -> problem(why.name());
        };
    }

    private static ResponseEntity<Object> problem(String why) {
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        problem.setProperty("why", why);
        return ResponseEntity.unprocessableContent().body(problem);
    }

    /**
     * The latest payments or, with {@code toKnow}, only those the customer was promised news of: the unconfirmed ones, and those
     * of the last day that were in doubt (the bank had to ask) and then completed late or did not happen after all.
     */
    @GetMapping("/payments")
    List<Payment> payments(Principal customer, @RequestParam(defaultValue = "false") boolean toKnow) {
        String which = toKnow ? """
                 where p.status = 'UNCONFIRMED'
                 or (p.status in ('COMPLETED_LATE', 'REJECTED') and p.inquiries > 0 and p.time_stamp > now() - interval '1 day')"""
                .replaceFirst("^\\s*", " ") : "";
        return database.transaction(s -> s.list(PAYMENTS + which + " order by p.time_stamp desc limit ?", CustomerController::payment,
                customer.getName(), PAGE));
    }

    @GetMapping("/payments/{id}")
    ResponseEntity<Payment> payment(Principal customer, @PathVariable UUID id) {
        return ResponseEntity.of(find(customer, id));
    }

    private Optional<Payment> find(Principal customer, UUID id) {
        return database.transaction(s -> s.first(PAYMENTS + " where p.id = ?", CustomerController::payment, customer.getName(), id));
    }

    private static Payment payment(ResultSet row) throws SQLException {
        return new Payment(row.getString("id"), row.getString("status"), row.getString("reason"), Session.instant(row, "time_stamp"),
                row.getString("payer"), row.getString("payee"), row.getString("payee_name"), row.getLong("cents"), row.getBoolean("by_bank"),
                row.getString("ordered_by"));
    }

    private static final class NotYoursException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /** A request that cannot be acted on, and the word the page shows for it. */
    private static final class NotUnderstoodException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        private final String why;

        NotUnderstoodException(String why, String detail) {
            super(detail);
            this.why = why;
        }
    }

    private Iban ownIban(Principal customer, String text) {
        Iban iban = iban(text);
        if (!people.owns(customer.getName(), iban)) {
            throw new NotYoursException();
        }
        return iban;
    }

    private static Iban iban(String text) {
        return Iban.parse(String.valueOf(text)).orElseThrow(() -> new NotUnderstoodException("NOT_AN_IBAN", "not an IBAN"));
    }

    /** Never the text "null": a missing name is no name. */
    private static String name(String text) {
        if (text == null) {
            throw new NotUnderstoodException("NOT_A_VALID_NAME", "no name");
        }
        return text.strip();
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail notUnderstood(IllegalArgumentException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, String.valueOf(e.getMessage()));
        if (e instanceof NotUnderstoodException known) {
            problem.setProperty("why", known.why);
        }
        return problem;
    }

    /** The same as an account that does not exist: that it does is nobody else's business. */
    @ExceptionHandler(NotYoursException.class)
    ProblemDetail notYours() {
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.NOT_FOUND);
        problem.setProperty("why", "NOT_OUR_CUSTOMER");
        return problem;
    }

    @ExceptionHandler(TooManyChecksException.class)
    ProblemDetail slowDown() {
        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.TOO_MANY_REQUESTS);
        problem.setProperty("why", "TOO_MANY_CHECKS");
        return problem;
    }
}
