package io.github.dromero001.tenseconds.apps.bank;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.dromero001.tenseconds.apps.bank.BankApplication.Settings;
import io.github.dromero001.tenseconds.apps.bank.BankApplication.Settings.Neighbour;
import io.github.dromero001.tenseconds.domain.Iban;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("The name check at the other bank")
class PayeeVerifierTest {

    private static final Iban ANE = Iban.withCheckDigits("ES", "90010000000000000001");
    private static final Iban JON = Iban.withCheckDigits("ES", "90020000000000000001");

    /** Takes the connection, starts an answer and never finishes it. */
    private static void answerHalf(ServerSocket server) {
        try (Socket socket = server.accept()) {
            socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 100\r\n\r\n{\"result\":".getBytes(US_ASCII));
            socket.getOutputStream().flush();
            Thread.sleep(Duration.ofMinutes(1));
        } catch (IOException | InterruptedException _) {
            // the test is over
        }
    }

    @Test
    @Timeout(value = 15, unit = TimeUnit.SECONDS)
    @DisplayName("EPC218-23 v1.0, 3.3.2: five seconds in all, even if the other bank starts answering and never finishes. The only test here with a real clock")
    void fiveSecondsInAll() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            Thread otherBank = Thread.ofPlatform().daemon().start(() -> answerHalf(server));
            try {
                Settings settings = new Settings("9001", null, null, null, null, 0, false,
                        Map.of("9002", new Neighbour("TSBKZZBB", "http://localhost:" + server.getLocalPort())));
                PayeeVerifier verifier = new PayeeVerifier(settings, Clock.systemUTC(), JsonMapper.builder().build());
                Instant start = Instant.now();
                assertThat(verifier.verify(ANE, JON, "Jon").result()).isEqualTo("NOAP");
                assertThat(Duration.between(start, Instant.now())).isBetween(Duration.ofMillis(4_500), Duration.ofMillis(5_500));
            } finally {
                otherBank.interrupt();
            }
        }
    }
}
