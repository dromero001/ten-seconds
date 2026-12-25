package io.github.dromero001.tenseconds.apps;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

/** Somebody at a browser: keeps the cookie and sends the token. Answers are the status and the body. */
final class Visitor {

    private final HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
    private final int port;
    private String token = "";

    Visitor(int port) {
        this.port = port;
    }

    static Visitor signedIn(int port, String username) throws Exception {
        Visitor visitor = new Visitor(port);
        assertThat(visitor.signIn(username, "ten-seconds")).startsWith("204");
        return visitor;
    }

    String signIn(String username, String password) throws Exception {
        token = field(get("/api/session"), "token", 0);
        String answer = send("POST", "/api/session", "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}");
        token = field(get("/api/session"), "token", 0);
        return answer;
    }

    void forgetToken() {
        token = "";
    }

    String get(String path) throws Exception {
        return send("GET", path, null);
    }

    String send(String method, String path, String body, String... headers) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).timeout(Duration.ofSeconds(10))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body))
                .header("Content-Type", "application/json").header("X-CSRF-TOKEN", token);
        for (int i = 0; i < headers.length; i += 2) {
            request.setHeader(headers[i], headers[i + 1]);
        }
        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        return response.statusCode() + " " + response.body();
    }

    /** The n-th value of a field in a flat JSON answer. */
    static String field(String json, String name, int n) {
        String[] parts = json.split("\"" + name + "\":");
        assertThat(parts.length).as("%s has a %s number %d", json, name, n).isGreaterThan(n + 1);
        return parts[n + 1].replaceAll("(?s)^\"?([^\",}\\]]*).*$", "$1");
    }

    String iban() throws Exception {
        return field(get("/api/accounts"), "iban", 0);
    }

    long balance() throws Exception {
        return Long.parseLong(field(get("/api/accounts"), "balanceInCents", 0));
    }

    private static String details(String payer, String payee, String payeeName, long cents) {
        return "\"payer\":\"" + payer + "\",\"payee\":\"" + payee + "\",\"payeeName\":\"" + payeeName + "\",\"amountInCents\":" + cents;
    }

    /** The name of the invented person who owns that account, as a customer who had it right would write it. */
    static String nameOf(String payee) {
        return switch (payee.substring(4)) {
            case "90010000000000000001" -> "Ane Etxebarria Lopez";
            case "90010000000000000002" -> "Mikel Agirre Ruiz";
            case "90020000000000000001" -> "Jon Goikoetxea Saez";
            case "90020000000000000002" -> "Panaderia Goizalde";
            default -> "Nobody";
        };
    }

    /** What the customer has to send back: the code of the page and its number. */
    String confirm(String payer, String payee, long cents) throws Exception {
        return confirm(payer, payee, nameOf(payee), cents);
    }

    String confirm(String payer, String payee, String payeeName, long cents) throws Exception {
        String answer = send("POST", "/api/codes", "{" + details(payer, payee, payeeName, cents) + "}");
        assertThat(answer).startsWith("200");
        return "\"codeId\":\"" + field(answer, "id", 0) + "\",\"code\":\"" + field(answer, "simulatedCode", 0) + "\"";
    }

    String pay(String key, String payee, long cents, String code, String acceptedWarning) throws Exception {
        return pay(key, payee, nameOf(payee), cents, code, acceptedWarning);
    }

    String pay(String key, String payee, String payeeName, long cents, String code, String acceptedWarning) throws Exception {
        return send("POST", "/api/payments", "{" + details(iban(), payee, payeeName, cents) + "," + code + ",\"acceptedWarning\":"
                + acceptedWarning + "}", "Idempotency-Key", key);
    }

    /** Without checking the name first, as a page of somebody else's might. */
    String payAs(String payee, String payeeName, long cents) throws Exception {
        return pay(UUID.randomUUID().toString(), payee, payeeName, cents, confirm(iban(), payee, payeeName, cents), "null");
    }

    String pay(String key, String payee, long cents) throws Exception {
        return pay(key, payee, cents, confirm(iban(), payee, cents), "null");
    }

    String pay(String payee, long cents) throws Exception {
        return pay(UUID.randomUUID().toString(), payee, cents);
    }
}
