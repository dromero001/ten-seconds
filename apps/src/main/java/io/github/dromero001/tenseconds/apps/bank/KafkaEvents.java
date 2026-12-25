package io.github.dromero001.tenseconds.apps.bank;

import io.github.dromero001.tenseconds.apps.FraudMessages.Event;
import io.github.dromero001.tenseconds.bank.PaymentEvent;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.json.JsonMapper;

/** Publishes events in Kafka and returns when the broker has them all. While it is down they wait in our database. */
final class KafkaEvents implements Consumer<List<PaymentEvent>> {

    private final KafkaTemplate<String, String> kafka;
    private final String topic;
    private final JsonMapper json;

    KafkaEvents(KafkaTemplate<String, String> kafka, String topic, JsonMapper json) {
        this.kafka = kafka;
        this.topic = topic;
        this.json = json;
    }

    @Override
    public void accept(List<PaymentEvent> events) {
        CompletableFuture<?>[] sent = events.stream()
                .map(e -> kafka.send(topic, e.account().value(), json.writeValueAsString(Event.of(e)))).toArray(CompletableFuture<?>[]::new);
        kafka.flush();
        CompletableFuture.allOf(sent).orTimeout(10, TimeUnit.SECONDS).join();
    }
}
