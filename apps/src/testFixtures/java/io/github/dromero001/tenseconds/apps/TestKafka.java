package io.github.dromero001.tenseconds.apps;

import org.springframework.kafka.test.EmbeddedKafkaKraftBroker;

/** A real Kafka broker inside this process, started once and without Docker. */
public final class TestKafka {

    private TestKafka() {
    }

    private static final class Server {
        static final EmbeddedKafkaKraftBroker INSTANCE = start();

        private static EmbeddedKafkaKraftBroker start() {
            EmbeddedKafkaKraftBroker broker = new EmbeddedKafkaKraftBroker(1, 1);
            broker.afterPropertiesSet();
            Runtime.getRuntime().addShutdownHook(new Thread(broker::destroy));
            return broker;
        }
    }

    public static String address() {
        return Server.INSTANCE.getBrokersAsString();
    }
}
