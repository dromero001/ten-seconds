package io.github.dromero001.tenseconds.apps;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.dromero001.tenseconds.apps.bank.SignIns;
import io.github.dromero001.tenseconds.bank.Authorisation;
import io.github.dromero001.tenseconds.bank.OutgoingPayment;
import io.github.dromero001.tenseconds.domain.Incident;
import io.github.dromero001.tenseconds.domain.JournalEntry;
import io.github.dromero001.tenseconds.domain.RejectReason;
import io.github.dromero001.tenseconds.fraud.Reason;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("The texts of the page")
class PageTextsTest {

    private static List<String> named(String prefix, Enum<?>[] codes) {
        return Stream.of(codes).map(code -> prefix + "_" + code.name()).toList();
    }

    @Test
    @DisplayName("cover everything the bank can say; that all the languages have the same ones, the compiler checks")
    void nothingIsMissing() throws Exception {
        String spanish = Files.readString(Path.of(System.getProperty("texts", "../web/src/app/texts"), "es.ts")); // the build says where
        List<String> names = Pattern.compile("^  (\\w+): '", Pattern.MULTILINE).matcher(spanish).results().map(m -> m.group(1)).toList();
        assertThat(names).doesNotHaveDuplicates()
                .containsAll(named("status", OutgoingPayment.Status.values()))
                .containsAll(named("count", OutgoingPayment.Status.values()))
                .containsAll(named("rejected", RejectReason.values()))
                .containsAll(named("incident", Incident.Kind.values()))
                .containsAll(named("signIn", SignIns.Outcome.values()))
                .containsAll(named("why", Authorisation.Why.values()))
                .containsAll(named("reason", Reason.values())).containsAll(named("advice", Reason.values()))
                // what the bank pays in the customer's place never reaches the customer's account
                .containsAll(Stream.of(JournalEntry.Reason.values()).filter(r -> r != JournalEntry.Reason.PAID && r != JournalEntry.Reason.PAID_LATE_BY_THE_BANK)
                        .map(r -> "movement_" + r).toList())
                .contains("check_MTCH", "check_CMTC", "check_NMTC", "check_NOAP");
    }
}
