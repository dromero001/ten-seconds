package io.github.dromero001.tenseconds.apps;

import io.github.dromero001.tenseconds.iso20022.WireMessage;
import io.github.dromero001.tenseconds.postgres.Outbox.Delivery;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Delivers messages between banks and clearing system. */
public final class HttpSender {

    public static final String PATH = "/interbank/messages";
    public static final String ROLE = "Message-Role";
    private static final Logger LOG = LoggerFactory.getLogger(HttpSender.class);
    private static final Duration PATIENCE = Duration.ofSeconds(2);
    private static final int REQUEST_TIMEOUT = 408;
    private static final int TOO_MANY_REQUESTS = 429;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(PATIENCE).build();

    /**
     * Delivered, refused or to be tried again. A reader that says "not valid" will say it again, so that is final; one that is
     * busy or slow (408, 429) or broken (5xx) may take it next time.
     */
    public Delivery send(String url, WireMessage message) {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url + PATH)).timeout(PATIENCE)
                .header("Content-Type", "application/xml").header(ROLE, message.role().name())
                .POST(HttpRequest.BodyPublishers.ofString(message.xml())).build();
        try {
            int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status < 300) {
                return new Delivery.Delivered();
            }
            if (status >= 400 && status < 500 && status != REQUEST_TIMEOUT && status != TOO_MANY_REQUESTS) {
                LOG.error("{} refused a {} with {}: it will not be sent again", url, message.role(), status);
                return new Delivery.Refused(status);
            }
            LOG.warn("{} answered {} to a {}: it will be sent again", url, status, message.role());
            return new Delivery.NotNow();
        } catch (IOException e) {
            LOG.debug("{} did not take a {}: {}", url, message.role(), e.toString());
            return new Delivery.NotNow();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Delivery.NotNow();
        }
    }
}
