package io.github.dromero001.tenseconds.fraud;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.dromero001.tenseconds.fraud.InventedLives.Count;
import io.github.dromero001.tenseconds.fraud.InventedLives.Kind;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("How much fraud the rules see, and how many honest payments they disturb")
class HowWellItWorksTest {

    private static String line(Map.Entry<Kind, Count> entry, Locale locale) {
        Count c = entry.getValue();
        return String.format(locale, "| `%s` | %d | %d | %d | %.1f %% | %.1f %% |", entry.getKey(), c.payments, c.warned, c.stopped,
                100.0 * (c.warned + c.stopped) / c.payments, 100.0 * c.noticedCents / c.cents);
    }

    @Test
    @DisplayName("the figures in the documents are these ones")
    void documentsTellTheTruth() throws IOException {
        Map<Kind, Count> counts = InventedLives.live(1, 20_000);
        Path docs = Path.of(System.getProperty("docs", "../docs")); // the build says where they are
        for (var document : Map.of("FRAUD.md", Locale.ROOT, "es/FRAUD.md", Locale.forLanguageTag("es-ES")).entrySet()) {
            String table = counts.entrySet().stream().map(e -> line(e, document.getValue())).collect(Collectors.joining("\n"));
            assertThat(Files.readString(docs.resolve(document.getKey())).replace("\r\n", "\n")).as(document.getKey()).contains(table);
        }
    }
}
