package io.github.dromero001.tenseconds.apps.bank;

import io.github.dromero001.tenseconds.apps.DemoControls;
import io.github.dromero001.tenseconds.apps.FraudMessages.Answer;
import io.github.dromero001.tenseconds.bank.FraudScreen;
import io.github.dromero001.tenseconds.bank.Screening;
import io.github.dromero001.tenseconds.domain.VerificationResult;
import io.github.dromero001.tenseconds.fraud.NameCheck;
import io.github.dromero001.tenseconds.fraud.Verdict;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/** Asks the fraud check over HTTP and waits no longer than its share of the ten seconds, whatever goes wrong. */
final class HttpFraudScreen implements FraudScreen {

    static final Duration PATIENCE = Duration.ofMillis(300);
    private static final Logger LOG = LoggerFactory.getLogger(HttpFraudScreen.class);

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(PATIENCE).build();
    private final URI checks;
    private final String secret;
    private final JsonMapper json;

    HttpFraudScreen(String url, String secret, JsonMapper json) {
        this.checks = URI.create(url + "/checks");
        this.secret = secret;
        this.json = json;
    }

    @Override
    public Screening screen(Question q) {
        var body = new io.github.dromero001.tenseconds.apps.FraudMessages.Question(q.order(), q.payer().value(), q.payee().value(),
                q.amount().cents(), q.balance().cents(), nameCheck(q.nameCheck()), q.acceptedWarning().orElse(null), q.recentPayments());
        CompletableFuture<HttpResponse<String>> answer = http.sendAsync(HttpRequest.newBuilder(checks)
                .header("Content-Type", "application/json").header(DemoControls.HEADER, secret)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(), HttpResponse.BodyHandlers.ofString());
        try {
            HttpResponse<String> response = answer.get(PATIENCE.toMillis(), TimeUnit.MILLISECONDS);
            if (response.statusCode() == 200) {
                return read(json.readValue(response.body(), Answer.class));
            }
            LOG.error("the fraud check answered {}", response.statusCode());
        } catch (TimeoutException | ExecutionException e) {
            answer.cancel(true);
            LOG.warn("no answer from the fraud check: {}", e.toString());
        } catch (JacksonException e) {
            LOG.error("the fraud check answered something else", e);
        } catch (InterruptedException e) {
            answer.cancel(true);
            Thread.currentThread().interrupt();
        }
        return new Screening.NotAvailable();
    }

    private static Screening read(Answer answer) {
        return answer.verdict() == Verdict.ALLOW ? new Screening.Allowed(answer.decision())
                : new Screening.Suspicious(answer.decision(), answer.verdict() == Verdict.STOP,
                        answer.reasons().stream().map(Enum::name).toList());
    }

    private static NameCheck nameCheck(VerificationResult result) {
        return switch (result) {
            case VerificationResult.Match() -> NameCheck.MATCH;
            case VerificationResult.CloseMatch(String _) -> NameCheck.CLOSE_MATCH;
            case VerificationResult.NoMatch() -> NameCheck.NO_MATCH;
            case VerificationResult.NotPossible() -> NameCheck.NOT_CHECKED;
        };
    }
}
