package io.github.dromero001.tenseconds.apps;

import io.github.dromero001.tenseconds.apps.bank.BankApplication;
import io.github.dromero001.tenseconds.apps.clearing.ClearingApplication;
import io.github.dromero001.tenseconds.apps.fraud.FraudApplication;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;

/** All the applications in one process, each with its own database and talking over HTTP. For the demo and the tests. */
public final class Network implements AutoCloseable {

    private final List<ConfigurableApplicationContext> running = new ArrayList<>();

    private Network() {
    }

    public record Ports(int bankA, int bankB, int clearing, int fraudA, int fraudB) {
    }

    public static Network start(Supplier<DataSource> newDatabase, String kafka, Ports ports) {
        Network network = new Network();
        String a = "http://localhost:" + ports.bankA();
        String b = "http://localhost:" + ports.bankB();
        String clearing = "http://localhost:" + ports.clearing();
        // only the banks may change the faults, silence a fraud check or ask it; nothing else on this computer knows this
        String secret = UUID.randomUUID().toString();
        network.run(ClearingApplication.class, "clearing", ports.clearing(), newDatabase, Map.of(
                "clearing.participants.TSBKZZAA.url", a, "clearing.participants.TSBKZZBB.url", b, "controls.secret", secret));
        for (boolean isA : new boolean[] {true, false}) {
            Map<String, Object> settings = new HashMap<>(Map.of("bank.clearing-url", clearing, "bank.demo-data", true,
                    "bank.directory.9001.url", a, "bank.directory.9002.url", b, "bank.controls-secret", secret));
            String entity = isA ? "9001" : "9002";
            int fraud = isA ? ports.fraudA() : ports.fraudB();
            network.run(FraudApplication.class, "fraud", fraud, newDatabase, Map.of("fraud.topic", "payments-" + entity,
                    "controls.secret", secret, "spring.kafka.bootstrap-servers", kafka));
            settings.put("bank.entity", entity);
            settings.put("bank.fraud-check-url", "http://localhost:" + fraud);
            settings.put("spring.kafka.bootstrap-servers", kafka);
            network.run(BankApplication.class, "bank", isA ? ports.bankA() : ports.bankB(), newDatabase, settings);
        }
        return network;
    }

    private void run(Class<?> application, String config, int port, Supplier<DataSource> newDatabase, Map<String, Object> settings) {
        Map<String, Object> all = new HashMap<>(settings);
        all.put("spring.config.name", config);
        all.put("server.port", port);
        // as arguments: what is given with properties() yields to the configuration file
        String[] arguments = all.entrySet().stream().map(e -> "--" + e.getKey() + "=" + e.getValue()).toArray(String[]::new);
        running.add(new SpringApplicationBuilder(application).registerShutdownHook(false)
                .initializers(context -> ((GenericApplicationContext) context).registerBean(DataSource.class, newDatabase::get)).run(arguments));
    }

    @Override
    public void close() {
        running.reversed().forEach(ConfigurableApplicationContext::close);
    }
}
