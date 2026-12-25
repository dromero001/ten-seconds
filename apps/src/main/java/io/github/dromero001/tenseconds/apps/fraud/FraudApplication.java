package io.github.dromero001.tenseconds.apps.fraud;

import io.github.dromero001.tenseconds.apps.BothLoopbacks;
import io.github.dromero001.tenseconds.apps.OpenPrograms;
import io.github.dromero001.tenseconds.fraud.FraudCheck;
import io.github.dromero001.tenseconds.fraud.Rules;
import io.github.dromero001.tenseconds.postgres.Database;
import io.github.dromero001.tenseconds.postgres.PostgresFraud;
import java.time.Clock;
import java.util.UUID;
import javax.sql.DataSource;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.core.JacksonException;

/** Each bank has its own: the history of its customers is nobody else's business. */
@SpringBootApplication
@Import({OpenPrograms.class, BothLoopbacks.class})
public class FraudApplication {

    public static void main(String[] args) {
        System.setProperty("spring.config.name", "fraud");
        SpringApplication.run(FraudApplication.class, args);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    PostgresFraud store(DataSource source) {
        return new PostgresFraud(Database.ofFraud(source));
    }

    @Bean
    FraudCheck fraudCheck(PostgresFraud store, Clock clock) {
        return new FraudCheck(store, Rules.CURRENT, clock, UUID::randomUUID);
    }

    /** The topic is ours: we read it, and we say how it is split. The bank only writes to it, and does not create it (ADR 6). */
    @Bean
    NewTopic payments(@Value("${fraud.topic}") String topic) {
        return TopicBuilder.name(topic).partitions(3).replicas(1).build();
    }

    /** While our database is down we wait; what cannot be understood is logged and left behind, because it never will be. */
    @Bean
    DefaultErrorHandler errorHandler() {
        DefaultErrorHandler handler = new DefaultErrorHandler(new FixedBackOff(1_000, FixedBackOff.UNLIMITED_ATTEMPTS));
        handler.addNotRetryableExceptions(JacksonException.class, IllegalArgumentException.class, NullPointerException.class);
        return handler;
    }
}
