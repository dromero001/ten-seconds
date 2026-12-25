package io.github.dromero001.tenseconds.apps.bank;

import io.github.dromero001.tenseconds.apps.BothLoopbacks;
import io.github.dromero001.tenseconds.apps.HttpSender;
import io.github.dromero001.tenseconds.apps.Work;
import io.github.dromero001.tenseconds.bank.Bank;
import io.github.dromero001.tenseconds.bank.BankDirectory;
import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Iban;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.domain.PaymentId;
import io.github.dromero001.tenseconds.iso20022.Iso20022Codec;
import io.github.dromero001.tenseconds.postgres.Database;
import io.github.dromero001.tenseconds.postgres.Events;
import io.github.dromero001.tenseconds.postgres.Outbox;
import io.github.dromero001.tenseconds.postgres.PostgresBank;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.json.JsonMapper;

@SpringBootApplication
@Import(BothLoopbacks.class)
@EnableConfigurationProperties(BankApplication.Settings.class)
public class BankApplication {

    /** @param controlsSecret what the clearing system and the fraud check expect from a bank, and from nobody else */
    @ConfigurationProperties("bank")
    public record Settings(String entity, String clearingUrl, String fraudCheckUrl, String controlsSecret, String eventsTopic,
                           long alwaysCheckedFromCents, boolean demoData, Map<String, Neighbour> directory) {

        public record Neighbour(String bic, String url) {
        }

        BankId id() {
            return new BankId(directory.get(entity).bic());
        }

        /** The bank that holds a Spanish account: its four digits after the check digits. */
        Optional<Neighbour> holderOf(Iban iban) {
            return iban.value().startsWith("ES") ? Optional.ofNullable(directory.get(iban.value().substring(4, 8))) : Optional.empty();
        }
    }

    public static void main(String[] args) {
        System.setProperty("spring.config.name", "bank");
        SpringApplication.run(BankApplication.class, args);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    Iso20022Codec codec(Clock clock) {
        return new Iso20022Codec(clock);
    }

    @Bean
    Database database(DataSource source) {
        return Database.ofBank(source);
    }

    @Bean
    PostgresBank store(Database database, Iso20022Codec codec, Settings settings, People people) {
        PostgresBank store = new PostgresBank(database, codec);
        if (settings.demoData()) {
            DemoData.openAccounts(database, store, people, settings.entity());
        }
        return store;
    }

    @Bean
    Bank bank(PostgresBank store, Clock clock, Settings settings, JsonMapper json) {
        BankDirectory directory = iban -> settings.holderOf(iban).map(neighbour -> new BankId(neighbour.bic()));
        return new Bank(settings.id(), store, directory, new HttpFraudScreen(settings.fraudCheckUrl(), settings.controlsSecret(), json),
                Money.ofCents(settings.alwaysCheckedFromCents()), clock, () -> new PaymentId(UUID.randomUUID()));
    }

    @Bean
    Work work(Bank bank, Database database, Settings settings, KafkaTemplate<String, String> kafka, JsonMapper json, Clock clock) {
        HttpSender http = new HttpSender();
        KafkaEvents events = new KafkaEvents(kafka, settings.eventsTopic(), json);
        return new Work(clock, new Work.Task("releaseExpired", bank::releaseExpired),
                new Work.Task("askAboutTheUnanswered", bank::askAboutTheUnanswered),
                new Work.Task("sendMessages", () -> Outbox.sendWaiting(database, (to, message) -> http.send(settings.clearingUrl(), message), 100)),
                new Work.Task("publishEvents", () -> Events.publishWaiting(database, events, 100)));
    }

    @Bean
    PayeeVerifier payeeVerifier(Settings settings, Clock clock, JsonMapper json) {
        return new PayeeVerifier(settings, clock, json);
    }
}
