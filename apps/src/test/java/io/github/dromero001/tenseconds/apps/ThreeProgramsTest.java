package io.github.dromero001.tenseconds.apps;

import static io.github.dromero001.tenseconds.apps.Visitor.field;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;

import io.github.dromero001.tenseconds.postgres.TestDatabase;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Two banks with their fraud checks and the clearing system, each on its own, over HTTP and against the real clock")
class ThreeProgramsTest {

    private static Network.Ports ports;
    private static Network network;
    private static Visitor ane;
    private static Visitor mikel;
    private static Visitor jon;
    private static Visitor bakery;
    private static Visitor operations;

    @BeforeAll
    static void start() throws Exception {
        ports = new Network.Ports(freePort(), freePort(), freePort(), freePort(), freePort());
        network = Network.start(TestDatabase::empty, TestKafka.address(), ports);
        ane = Visitor.signedIn(ports.bankA(), "ane");
        mikel = Visitor.signedIn(ports.bankA(), "mikel");
        jon = Visitor.signedIn(ports.bankB(), "jon");
        bakery = Visitor.signedIn(ports.bankB(), "goizalde");
        operations = Visitor.signedIn(ports.bankA(), "operations");
    }

    @AfterAll
    static void stop() {
        network.close();
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static String check(String payee, String name) throws Exception {
        return ane.send("POST", "/api/verifications", "{\"payer\":\"" + ane.iban() + "\",\"payee\":\"" + payee + "\",\"name\":\"" + name + "\"}");
    }

    private static String faults(int delayMillis, String roles) {
        return "{\"lossPercent\":0,\"duplicatePercent\":0,\"delayMillis\":" + delayMillis + ",\"roles\":[" + roles + "]}";
    }

    private static void misbehave(int delayMillis, String roles) throws Exception {
        assertThat(operations.send("PUT", "/api/operations/faults", faults(delayMillis, roles))).startsWith("200");
    }

    private static void silenceTheFraudCheck(boolean silent) throws Exception {
        assertThat(operations.send("PUT", "/api/operations/silence", "{\"silent\":" + silent + "}")).startsWith("200");
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }

    private static void waitFor(String payment, String status, Duration atMost) throws Exception {
        Instant end = Instant.now().plus(atMost);
        String last = "";
        while (Instant.now().isBefore(end)) {
            last = field(ane.get("/api/payments/" + payment), "status", 0);
            if (last.equals(status)) {
                return;
            }
            Thread.sleep(50);
        }
        assertThat(last).isEqualTo(status);
    }

    @Test
    @DisplayName("the name is checked at the other bank")
    void checksTheName() throws Exception {
        assertThat(check(jon.iban(), "Jon Goikoetxea Saez")).contains("MTCH");
        assertThat(check(bakery.iban(), "Panaderia Goizalde")).contains("CMTC").contains("Panadería Goizalde S.L.");
        assertThat(check(jon.iban(), "Someone Else")).contains("NMTC");
        assertThat(check("ES0000000000000000000000", "Jon")).startsWith("400");
        // the bank asked also limits how often each of its accounts is asked about, whoever asks
        Visitor direct = new Visitor(ports.bankB());
        String question = "{\"iban\":\"" + bakery.iban() + "\",\"name\":\"Panaderia Goizalde\"}";
        String last = "";
        for (int i = 0; i < 120 && !last.startsWith("429"); i++) {
            last = direct.send("POST", "/interbank/verifications", question);
        }
        assertThat(last).startsWith("429");
        assertThat(check(bakery.iban(), "Panaderia Goizalde")).as("too many questions about it: it could not be checked").contains("NOAP");
        assertThat(check(jon.iban(), "Jon Goikoetxea Saez")).as("the other accounts are not affected").contains("MTCH");
    }

    @Test
    @DisplayName("the bank checks the name itself when the customer skipped the check, or checked another name")
    void checksTheNameItself() throws Exception {
        // most of the balance to a name that is not the account's: two reasons, enough for a warning whatever else has happened
        long mostOfIt = ane.balance() * 9 / 10;
        assertThat(ane.payAs(jon.iban(), "Otra Persona", mostOfIt)).startsWith("409").contains("NAME_DOES_NOT_MATCH", "MOST_OF_THE_BALANCE");
        assertThat(check(jon.iban(), "Jon Goikoetxea Saez")).contains("MTCH");
        assertThat(ane.payAs(jon.iban(), "Otra Persona", mostOfIt)).as("the name that was checked is not the one paid").startsWith("409")
                .contains("NAME_DOES_NOT_MATCH");
        assertThat(ane.payAs(jon.iban(), "Jon Goikoetxea Saez", 100)).as("a name that matches, unchecked by the customer, is fine").startsWith("202");
    }

    @Test
    @DisplayName("a payment arrives, and twice the same key is one payment")
    void aPaymentArrives() throws Exception {
        long before = bakery.balance();
        String key = newKey();
        String answer = ane.pay(key, bakery.iban(), 1_234);
        assertThat(answer).as("who ordered it is written down").contains("\"orderedBy\":\"ane\"");
        String payment = field(answer, "id", 0);
        assertThat(field(ane.pay(key, bakery.iban(), 1_234), "id", 0)).isEqualTo(payment);
        waitFor(payment, "COMPLETED", Duration.ofSeconds(5));
        for (int i = 0; i < 40 && bakery.balance() == before; i++) {
            Thread.sleep(50);
        }
        assertThat(bakery.balance()).isEqualTo(before + 1_234);
        assertThat(bakery.get("/api/accounts/" + bakery.iban() + "/movements")).contains("\"reason\":\"RECEIVED\"").contains("Ane Etxebarria López");
        assertThat(ane.get("/api/accounts/" + ane.iban() + "/movements")).contains("\"who\":\"Panaderia Goizalde\"");
    }

    @Test
    @DisplayName("the answer takes twelve seconds: the money comes back at ten, and at twelve the payment turns out to have been made")
    void theQuestionOfTheProject() throws Exception {
        misbehave(12_000, "\"PAYMENT_RESULT\"");
        try {
            String payment = field(ane.pay(jon.iban(), 5_000), "id", 0);
            String movements = "/api/accounts/" + ane.iban() + "/movements";
            assertThat(ane.get(movements)).contains("\"RESERVED\",\"cents\":-5000").doesNotContain("\"RELEASED\",\"cents\":5000");
            waitFor(payment, "UNCONFIRMED", Duration.ofSeconds(11));
            assertThat(ane.get(movements)).contains("\"RELEASED\",\"cents\":5000");
            waitFor(payment, "COMPLETED_LATE", Duration.ofSeconds(6));
            String overview = operations.get("/api/operations");
            assertThat(overview).startsWith("200").contains(payment, "COMPLETED_LATE");
            assertThat(Integer.parseInt(field(overview, "overFiveSeconds", 0))).as("the five seconds are measured").isPositive();
            String plain = field(ane.pay(jon.iban(), 100), "id", 0);
            assertThat(ane.get("/api/payments?toKnow=true")).as("the customer was promised news of the late one, not of an ordinary one")
                    .contains(payment).doesNotContain(plain);
        } finally {
            misbehave(0, "");
        }
    }

    @Test
    @DisplayName("everything eight seconds late: unconfirmed at ten, rejected at fifteen, and the customer is promised news of it")
    void rejectedAfterDoubt() throws Exception {
        misbehave(8_000, "\"ORDER\",\"PAYMENT_RESULT\",\"SETTLEMENT_NOTICE\"");
        try {
            String payment = field(ane.pay(jon.iban(), 700), "id", 0);
            waitFor(payment, "UNCONFIRMED", Duration.ofSeconds(11));
            assertThat(ane.get("/api/payments?toKnow=true")).contains(payment);
            waitFor(payment, "REJECTED", Duration.ofSeconds(8));
            assertThat(ane.get("/api/payments/" + payment)).contains("TIME_OUT");
            assertThat(ane.get("/api/payments?toKnow=true")).as("rejected after the doubt: still to be told").contains(payment);
        } finally {
            misbehave(0, "");
        }
    }

    @Test
    @DisplayName("the fraud check learns from Kafka, stops or warns with its reasons, and lets the customer who has read them go ahead")
    void warns() throws Exception {
        for (int i = 0; i < 4; i++) {
            assertThat(mikel.pay(bakery.iban(), 100)).startsWith("202");
        }
        // most of whatever is left, so that the test does not depend on what the other tests have spent
        long mostOfMikels = mikel.balance() * 9 / 10;
        String warning = "";
        Instant end = Instant.now().plusSeconds(15);
        while (!warning.contains("MANY_PAYMENTS") && Instant.now().isBefore(end)) {
            Thread.sleep(100);
            warning = mikel.pay(bakery.iban(), mostOfMikels);
            assertThat(warning).startsWith("409").contains("HIGH_AMOUNT_TO_NEW_PAYEE", "MOST_OF_THE_BALANCE");
        }
        assertThat(warning).as("the bank told it of those four payments, before Kafka did").contains("MANY_PAYMENTS").contains("\"conclusive\":true");
        String key = newKey();
        String stopped = mikel.confirm(mikel.iban(), bakery.iban(), mostOfMikels);
        assertThat(mikel.pay(key, bakery.iban(), mostOfMikels, stopped, "\"" + field(warning, "decision", 0) + "\"")).startsWith("409");

        long mostOfJons = jon.balance() * 9 / 10;
        String confirmation = jon.confirm(jon.iban(), ane.iban(), mostOfJons);
        String large = jon.pay(key, ane.iban(), mostOfJons, confirmation, "null");
        assertThat(large).startsWith("409").contains("\"conclusive\":false");
        assertThat(jon.pay(key, ane.iban(), mostOfJons, confirmation, "\"" + field(large, "decision", 0) + "\"")).startsWith("202");
    }

    @Test
    @DisplayName("if the fraud check does not answer, nobody waits: a small payment goes out and a large one does not")
    void withoutFraudCheck() throws Exception {
        ane.pay(jon.iban(), 100); // what is slow the first time is not what we measure
        silenceTheFraudCheck(true);
        try {
            Instant start = Instant.now();
            assertThat(ane.pay(jon.iban(), 100)).startsWith("202");
            assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(1));
            assertThat(ane.pay(jon.iban(), 50_000)).startsWith("422").contains("CANNOT_BE_CHECKED");
        } finally {
            silenceTheFraudCheck(false);
        }
    }

    @Test
    @DisplayName("nobody comes in without the password, and a customer sees nothing of anybody else")
    void eachToTheirOwn() throws Exception {
        Visitor stranger = new Visitor(ports.bankA());
        assertThat(stranger.get("/api/accounts")).startsWith("401");
        assertThat(stranger.signIn("ane", "guess")).startsWith("401").contains("WRONG_PASSWORD");
        assertThat(stranger.signIn("nobody", "guess")).startsWith("401").contains("WRONG_PASSWORD");
        assertThat(operations.get("/api/operations")).as("the bank's people see who could not get in")
                .contains("\"failedSignIns\"", "\"username\":\"ane\"", "\"username\":\"nobody\"", "WRONG_PASSWORD");

        String payment = field(ane.pay(jon.iban(), 100), "id", 0);
        assertThat(mikel.get("/api/accounts")).doesNotContain(ane.iban());
        assertThat(mikel.get("/api/accounts/" + ane.iban() + "/movements")).startsWith("404");
        assertThat(mikel.get("/api/payments/" + payment)).startsWith("404");
        assertThat(mikel.get("/api/payments")).doesNotContain(payment);
        assertThat(mikel.send("POST", "/api/codes", "{\"payer\":\"" + ane.iban() + "\",\"payee\":\"" + jon.iban()
                + "\",\"payeeName\":\"Jon\",\"amountInCents\":1}")).startsWith("404");
        assertThat(ane.get("/api/operations")).startsWith("403");
        assertThat(Visitor.signedIn(ports.bankA(), "operations").get("/api/accounts")).startsWith("403");
    }

    @Test
    @DisplayName("another page cannot act for the customer, and after signing out neither can this one")
    void onlyFromOurPage() throws Exception {
        Visitor visitor = Visitor.signedIn(ports.bankA(), "ane");
        visitor.forgetToken();
        assertThat(visitor.send("DELETE", "/api/session", null)).startsWith("403");
        assertThat(visitor.get("/api/accounts")).startsWith("200");
        Visitor other = Visitor.signedIn(ports.bankA(), "ane");
        assertThat(other.send("DELETE", "/api/session", null)).startsWith("204");
        assertThat(other.get("/api/accounts")).startsWith("401");
    }

    @Test
    @DisplayName("without the code of that same payment, no money leaves")
    void needsTheCode() throws Exception {
        String forOneEuro = ane.confirm(ane.iban(), jon.iban(), 100);
        assertThat(ane.pay(newKey(), jon.iban(), 90_000, forOneEuro, "null")).startsWith("422").contains("CODE_NO_LONGER_GOOD");
        assertThat(ane.pay(newKey(), bakery.iban(), 100, forOneEuro, "null")).startsWith("422").contains("CODE_NO_LONGER_GOOD");
        assertThat(ane.pay(newKey(), jon.iban(), 100, forOneEuro.replaceAll("\"code\":\"\\d+", "\"code\":\"x"), "null")).contains("WRONG_CODE");
        assertThat(ane.pay(newKey(), jon.iban(), 100, "\"code\":\"000000\"", "null")).contains("NOT_CONFIRMED");
        // the answer got lost and the customer sends the same order again, however it is confirmed this time: the same payment
        String key = newKey();
        String paid = field(ane.pay(key, jon.iban(), 100), "id", 0);
        assertThat(ane.pay(key, jon.iban(), 100, "\"codeId\":\"" + UUID.randomUUID() + "\",\"code\":\"000000\"", "null"))
                .startsWith("202").contains(paid);
        assertThat(ane.pay(key, jon.iban(), 100, "\"code\":\"000000\"", "null")).startsWith("202").contains(paid);
    }

    @Test
    @DisplayName("all of them answer at the two addresses of this computer: a browser that tries the other one first loses two seconds")
    void bothLoopbacks() throws Exception {
        InetAddress ipv6 = InetAddress.getByName("::1");
        assumeThat(NetworkInterface.getByInetAddress(ipv6)).isNotNull();
        for (int port : new int[] {ports.bankA(), ports.bankB(), ports.clearing(), ports.fraudA(), ports.fraudB()}) {
            for (InetAddress address : new InetAddress[] {ipv6, InetAddress.getByName("127.0.0.1")}) {
                try (Socket socket = new Socket()) {
                    socket.connect(new InetSocketAddress(address, port), 500);
                }
            }
        }
    }

    @Test
    @DisplayName("only Operations can break the network or silence the fraud check, and only through the bank")
    void onlyOperationsBreakTheNetwork() throws Exception {
        assertThat(new Visitor(ports.bankA()).get("/api/operations/faults")).startsWith("401");
        assertThat(new Visitor(ports.bankA()).send("PUT", "/api/operations/faults", faults(0, ""))).as("no page token either").startsWith("403");
        assertThat(ane.send("PUT", "/api/operations/faults", faults(0, ""))).startsWith("403");
        assertThat(ane.send("PUT", "/api/operations/silence", "{\"silent\":false}")).startsWith("403");
        assertThat(operations.get("/api/operations/faults")).startsWith("200").contains("\"lossPercent\":0");
        assertThat(operations.get("/api/operations/silence")).startsWith("200").contains("\"silent\":false");
        assertThat(operations.send("PUT", "/api/operations/faults", "{\"lossPercent\":200}")).as("the clearing system's own answer").startsWith("400");
        // from outside the banks, the clearing system and the fraud check do not listen
        assertThat(new Visitor(ports.clearing()).send("PUT", "/api/faults", faults(0, ""))).startsWith("401");
        assertThat(new Visitor(ports.clearing()).get("/api/faults")).startsWith("401");
        assertThat(new Visitor(ports.fraudA()).send("PUT", "/api/silence", "{\"silent\":true}")).startsWith("401");
        assertThat(new Visitor(ports.fraudA()).send("POST", "/checks", "{}")).startsWith("401");
        assertThat(new Visitor(ports.fraudA()).get("/actuator/health")).as("their health stays open").startsWith("200");
    }

    @Test
    @DisplayName("each program says how its repeated tasks are doing, to anybody")
    void health() throws Exception {
        for (int port : new int[] {ports.bankA(), ports.clearing()}) {
            assertThat(new Visitor(port).get("/actuator/health")).startsWith("200").contains("\"status\":\"UP\"", "sendMessages");
        }
    }

    @Test
    @DisplayName("what is not one of our messages is refused")
    void refusesNonsense() throws Exception {
        assertThat(new Visitor(ports.bankA()).send("POST", "/interbank/messages", "<x/>", "Content-Type", "application/xml", "Message-Role", "ORDER"))
                .startsWith("400");
        assertThat(ane.pay("not-a-key", jon.iban(), 100)).startsWith("400");
        assertThat(ane.pay(jon.iban(), 99_999_999)).startsWith("422").contains("NOT_ENOUGH_MONEY");
        // without a name there is no payee called "null"
        String nameless = "{\"payer\":\"" + ane.iban() + "\",\"payee\":\"" + jon.iban() + "\",\"amountInCents\":100}";
        assertThat(ane.send("POST", "/api/codes", nameless)).startsWith("400").contains("NOT_A_VALID_NAME");
        assertThat(ane.send("POST", "/api/verifications", nameless)).startsWith("400").contains("NOT_A_VALID_NAME");
        assertThat(new Visitor(ports.bankB()).send("POST", "/interbank/verifications", "{\"iban\":\"" + jon.iban() + "\"}")).startsWith("400");
    }
}
