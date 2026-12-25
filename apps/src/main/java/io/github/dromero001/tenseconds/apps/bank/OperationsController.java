package io.github.dromero001.tenseconds.apps.bank;

import io.github.dromero001.tenseconds.apps.DemoControls;
import io.github.dromero001.tenseconds.domain.LedgerAccount.Internal;
import io.github.dromero001.tenseconds.postgres.Database;
import io.github.dromero001.tenseconds.postgres.Incidents;
import io.github.dromero001.tenseconds.postgres.Outbox;
import io.github.dromero001.tenseconds.postgres.Session;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What the bank's own people look at, and the controls of the demonstration: they reach the clearing system and the fraud check
 * only through here, with the secret those two expect, so that only Operations can break the network.
 */
@RestController
@RequestMapping("/api/operations")
class OperationsController {

    /**
     * @param toRecoverInCents what the bank has paid for its customers and somebody has to recover (ADR 3)
     * @param notChecked payments that went out without the fraud check
     * @param messagesNotDelivered messages the clearing system refused, or that could not be delivered after many tries (ADR 5)
     * @param incidents messages that contradicted what the bank knew, or spoke of payments it never had
     * @param failedSignIns attempts of the last day that did not get in
     * @param answeredToday payments of today that got an answer, and how many of them took more than five seconds (EPC004-16 2025 v1.1, 4.2.3 B)
     */
    record Overview(Map<String, Integer> byStatus, long toRecoverInCents, int notChecked, List<Odd> odd, int messagesNotDelivered,
                    List<Incident> incidents, List<SignIns.Attempt> failedSignIns, Answered answeredToday) {
    }

    record Answered(int payments, int overFiveSeconds) {
    }

    /** A payment to look at. {@code paidByTheBank}: it arrived late and the customer no longer had the money. */
    record Odd(String id, String status, long amountInCents, Instant timeStamp, int inquiries, boolean paidByTheBank) {
    }

    record Incident(String payment, String kind, Instant at) {
    }

    private static final Duration PATIENCE = Duration.ofSeconds(5);

    private final Database database;
    private final BankApplication.Settings settings;
    private final SignIns signIns;
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(PATIENCE).build();

    OperationsController(Database database, BankApplication.Settings settings, SignIns signIns) {
        this.database = database;
        this.settings = settings;
        this.signIns = signIns;
    }

    @GetMapping
    Overview overview() {
        return database.transaction(s -> {
            Map<String, Integer> byStatus = new TreeMap<>();
            s.list("select status, count(*)::int as n from outgoing_payment group by status",
                    row -> Map.entry(row.getString("status"), row.getInt("n"))).forEach(e -> byStatus.put(e.getKey(), e.getValue()));
            // what is missing in the recovery account is what customers owe
            long toRecover = -s.first("select coalesce(sum(cents), 0) as cents from posting where account = ?", row -> row.getLong("cents"),
                    Internal.LATE_CONFIRMATIONS_TO_RECOVER.name()).orElseThrow();
            int notChecked = s.first("select count(*)::int as n from outgoing_payment where fraud_decision is null", row -> row.getInt("n"))
                    .orElseThrow();
            List<Odd> odd = s.list("""
                    select p.*, exists (select 1 from journal_entry e where e.payment = p.id and e.reason = 'PAID_LATE_BY_THE_BANK') as by_bank
                    from outgoing_payment p where status in ('UNCONFIRMED', 'COMPLETED_LATE') order by time_stamp desc limit 50""",
                    row -> new Odd(row.getString("id"), row.getString("status"), row.getLong("cents"), Session.instant(row, "time_stamp"),
                            row.getInt("inquiries"), row.getBoolean("by_bank")));
            List<Incident> incidents = Incidents.latest(s, 50).stream()
                    .map(i -> new Incident(i.payment().toString(), i.kind().name(), i.at())).toList();
            Answered answered = s.first("""
                    select count(*)::int as n, count(*) filter (where answered_at > time_stamp + interval '5 seconds')::int as late
                    from outgoing_payment where answered_at is not null and time_stamp > now() - interval '1 day'""",
                    row -> new Answered(row.getInt("n"), row.getInt("late"))).orElseThrow();
            return new Overview(byStatus, toRecover, notChecked, odd, Outbox.notDelivered(s), incidents, signIns.recentFailures(s, 20), answered);
        });
    }

    // --- the controls of the demonstration, passed on as they are ----------------------------------------------------

    @GetMapping("/faults")
    ResponseEntity<String> faults() {
        return passOn("GET", settings.clearingUrl() + "/api/faults", null);
    }

    @PutMapping("/faults")
    ResponseEntity<String> misbehave(@RequestBody String how) {
        return passOn("PUT", settings.clearingUrl() + "/api/faults", how);
    }

    @GetMapping("/silence")
    ResponseEntity<String> silence() {
        return passOn("GET", settings.fraudCheckUrl() + "/api/silence", null);
    }

    @PutMapping("/silence")
    ResponseEntity<String> silence(@RequestBody String wanted) {
        return passOn("PUT", settings.fraudCheckUrl() + "/api/silence", wanted);
    }

    /** The other program's answer, status and all; 502 if it does not answer. */
    private ResponseEntity<String> passOn(String method, String url, String body) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(PATIENCE)
                .header("Content-Type", "application/json").header(DemoControls.HEADER, settings.controlsSecret())
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)).build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            return ResponseEntity.status(response.statusCode()).contentType(MediaType.APPLICATION_JSON).body(response.body());
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).build();
        }
    }
}
