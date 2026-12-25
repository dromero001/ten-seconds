package io.github.dromero001.tenseconds.demo;

import io.github.dromero001.tenseconds.apps.Network;
import io.github.dromero001.tenseconds.apps.TestKafka;
import io.github.dromero001.tenseconds.postgres.TestDatabase;

/** Two banks and the clearing system in one command, with their own PostgreSQL and Kafka and nothing to install. */
public final class Demo {

    private Demo() {
    }

    public static void main(String[] args) {
        Network network = Network.start(TestDatabase::empty, TestKafka.address(), new Network.Ports(8101, 8102, 8100, 8111, 8112));
        Runtime.getRuntime().addShutdownHook(new Thread(network::close));
        System.out.printf("%n  Ten Seconds is running. Everything is invented and disappears when it stops (Ctrl+C).%n%n"
                + "  Bank A  http://localhost:8101%n  Bank B  http://localhost:8102%n%n");
    }
}
