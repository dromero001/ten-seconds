package io.github.dromero001.tenseconds.apps.bank;

import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.VerificationResult;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asks the payee's bank whether name and IBAN belong together. No answer in five seconds (EPC218-23 v1.0, 3.3.2) is "it could not
 * be checked", never a match.
 */
final class PayeeVerifier {

    /** As it travels between banks, with the codes of EPC103-24 v1.1.1, 4.2.5. */
    record Answer(String result, String registeredName) {

        static Answer of(VerificationResult result) {
            return switch (result) {
                case VerificationResult.Match() -> new Answer("MTCH", null);
                case VerificationResult.CloseMatch(String name) -> new Answer("CMTC", name);
                case VerificationResult.NoMatch() -> new Answer("NMTC", null);
                case VerificationResult.NotPossible() -> new Answer("NOAP", null);
            };
        }

        /** From another bank: anything we do not expect is "it could not be checked". */
        VerificationResult toDomain() {
            return switch (String.valueOf(result)) {
                case "MTCH" -> new VerificationResult.Match();
                case "CMTC" -> new VerificationResult.CloseMatch(String.valueOf(registeredName));
                case "NMTC" -> new VerificationResult.NoMatch();
                default -> new VerificationResult.NotPossible();
            };
        }
    }

    record Question(String iban, String name) {
    }

    static final class TooManyChecksException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /** What was asked and answered. The payment is judged by this, not by what the page says it saw. */
    private record Seen(Iban whoAsked, Iban payee, String name) {
    }

    private record Result(VerificationResult result, Instant at) {
    }

    private static final Duration REMEMBERED = Duration.ofMinutes(15);
    private static final Answer NOT_POSSIBLE = Answer.of(new VerificationResult.NotPossible());
    /** For everything: connecting, waiting and reading the answer. The payer is waiting at the screen meanwhile. */
    private static final Duration PATIENCE = Duration.ofSeconds(5);
    private static final Duration CONNECTING = Duration.ofSeconds(1);
    /** Enough to pay, too few to find out who owns each account by asking. */
    private static final int CHECKS_AN_HOUR = 30;

    private final BankApplication.Settings settings;
    private final Clock clock;
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(CONNECTING).build();
    private final JsonMapper json;
    private final Pace<Iban> checksByEachCustomer;
    private final Map<Seen, Result> seen = new ConcurrentHashMap<>();

    PayeeVerifier(BankApplication.Settings settings, Clock clock, JsonMapper json) {
        this.settings = settings;
        this.clock = clock;
        this.json = json;
        this.checksByEachCustomer = new Pace<>(clock, CHECKS_AN_HOUR, Duration.ofHours(1));
    }

    /** For the customer, who asks before paying and may not ask too often. */
    Answer verify(Iban whoAsks, Iban payee, String name) {
        if (!checksByEachCustomer.allows(whoAsks)) {
            throw new TooManyChecksException();
        }
        return remember(whoAsks, payee, name, ask(payee, name));
    }

    /**
     * What this customer was told about this name a moment ago. If nothing, because the customer skipped the check or checked
     * another name, the bank asks now on its own account: the check is the bank's duty, not the customer's choice (Regulation (EU)
     * 2024/886). Only a bank that really does not answer leaves it as not possible.
     */
    VerificationResult resultFor(Iban whoAsked, Iban payee, String name) {
        Result result = seen.get(new Seen(whoAsked, payee, name.strip()));
        if (result != null && !result.at().plus(REMEMBERED).isBefore(clock.instant())) {
            return result.result();
        }
        return remember(whoAsked, payee, name, ask(payee, name)).toDomain();
    }

    private Answer remember(Iban whoAsks, Iban payee, String name, Answer answer) {
        Instant now = clock.instant();
        seen.values().removeIf(earlier -> earlier.at().plus(REMEMBERED).isBefore(now));
        seen.put(new Seen(whoAsks, payee, name.strip()), new Result(answer.toDomain(), now));
        return answer;
    }

    private Answer ask(Iban payee, String name) {
        return settings.holderOf(payee).map(neighbour -> {
            HttpRequest request = HttpRequest.newBuilder(URI.create(neighbour.url() + "/interbank/verifications"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(new Question(payee.value(), name)))).build();
            CompletableFuture<HttpResponse<String>> answer = http.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            try {
                HttpResponse<String> response = answer.get(PATIENCE.toMillis(), TimeUnit.MILLISECONDS);
                if (response.statusCode() != 200) {
                    return NOT_POSSIBLE;
                }
                Answer read = json.readValue(response.body(), Answer.class);
                return read == null ? NOT_POSSIBLE : read;
            } catch (TimeoutException | ExecutionException | JacksonException e) {
                answer.cancel(true);
                return NOT_POSSIBLE;
            } catch (InterruptedException e) {
                answer.cancel(true);
                Thread.currentThread().interrupt();
                return NOT_POSSIBLE;
            }
        }).orElse(NOT_POSSIBLE);
    }

}
