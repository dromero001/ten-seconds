package io.github.dromero001.tenseconds.apps.clearing;

import io.github.dromero001.tenseconds.apps.HttpSender;
import io.github.dromero001.tenseconds.apps.BothLoopbacks;
import io.github.dromero001.tenseconds.apps.OpenPrograms;
import io.github.dromero001.tenseconds.apps.Work;
import io.github.dromero001.tenseconds.clearing.ClearingSystem;
import io.github.dromero001.tenseconds.domain.BankId;
import io.github.dromero001.tenseconds.domain.Money;
import io.github.dromero001.tenseconds.iso20022.Iso20022Codec;
import io.github.dromero001.tenseconds.postgres.Database;
import io.github.dromero001.tenseconds.postgres.Outbox;
import io.github.dromero001.tenseconds.postgres.PostgresClearing;
import java.time.Clock;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import({OpenPrograms.class, BothLoopbacks.class})
@EnableConfigurationProperties(ClearingApplication.Settings.class)
public class ClearingApplication {

    @ConfigurationProperties("clearing")
    public record Settings(Map<String, Participant> participants) {
        public record Participant(String url, long coverInCents) {
        }
    }

    public static void main(String[] args) {
        System.setProperty("spring.config.name", "clearing");
        SpringApplication.run(ClearingApplication.class, args);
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
        return Database.ofClearing(source);
    }

    @Bean
    ClearingSystem clearingSystem(Database database, Iso20022Codec codec, Clock clock, Settings settings) {
        PostgresClearing store = new PostgresClearing(database, codec);
        settings.participants().forEach((bic, participant) -> {
            BankId bank = new BankId(bic);
            if (!store.run(data -> data.takesPart(bank))) {
                store.admit(bank, Money.ofCents(participant.coverInCents()));
            }
        });
        return new ClearingSystem(store, clock);
    }

    @Bean
    FaultyNetwork network(Settings settings) {
        HttpSender http = new HttpSender();
        return new FaultyNetwork((to, message) -> http.send(settings.participants().get(to.code()).url(), message));
    }

    @Bean
    Work work(ClearingSystem clearing, Database database, FaultyNetwork network, Clock clock) {
        return new Work(clock, new Work.Task("rejectExpired", clearing::rejectExpired),
                new Work.Task("sendMessages", () -> Outbox.sendWaiting(database, network, 100)));
    }
}
