package io.github.dromero001.tenseconds.domain;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.dromero001.tenseconds.domain.VerificationResult.CloseMatch;
import io.github.dromero001.tenseconds.domain.VerificationResult.Match;
import io.github.dromero001.tenseconds.domain.VerificationResult.NoMatch;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("Comparing the payee's name (EPC288-23 v1.0, section II)")
class PayeeNameMatcherTest {

    private static VerificationResult person(String given, String registered) {
        return PayeeNameMatcher.compare(given, List.of(Holder.person(registered)));
    }

    private static VerificationResult company(String given, String registered) {
        return PayeeNameMatcher.compare(given, List.of(Holder.company(registered)));
    }

    @ParameterizedTest(name = "{0} = {1}")
    @CsvSource({
            "ane etxebarria lopez, Ane Etxebarria López",
            "Dra. Ane Etxebarria López, Ane Etxebarria López",
            "Jorg Muller, Jörg Müller",
            "Joerg Mueller, Jörg Müller",
            "Søren Jensen, Soeren Jensen",
            "Maria O'Connor, María O’Connor",
            "Jean-Luc Moreau, Jean Luc Moreau",
    })
    @DisplayName("II.0 and II.1: case, accents, punctuation and titles do not count")
    void match(String given, String registered) {
        assertThat(person(given, registered)).isEqualTo(new Match());
    }

    @ParameterizedTest(name = "{0} ~ {1}")
    @CsvSource({
            "Ane Etxebaria López, Ane Etxebarria López",   // a letter missing
            "Ane Etxebarira López, Ane Etxebarria López",  // two letters swapped
            "A. Etxebarria López, Ane Etxebarria López",   // initial
            "Ane Echevarría López, Ane Etxebarria López",  // sounds the same
            "Etxebarria López Ane, Ane Etxebarria López",  // our choice: order
            "Ane Etxebarria, Ane Etxebarria López",        // our choice: second surname left out
    })
    @DisplayName("II.2: a small difference in a person's name is a close match that tells the registered name")
    void closePerson(String given, String registered) {
        assertThat(person(given, registered)).isEqualTo(new CloseMatch(registered));
    }

    @ParameterizedTest(name = "{0} <> {1}")
    @CsvSource({
            "Jon Agirre, Ane Etxebarria López",
            "Ana Etxebarria López, Ane Etxebarria López",  // a short name with one letter changed is another name
            "Ane, Ane Etxebarria López",
            "Etxebarria, Ane Etxebarria López",
            "J. Etxebarria López, Ane Etxebarria López",
            "Ane Etxebaria Lopes, Ane Etxebarria López",   // two typos
            "'', Ane Etxebarria López",
            "..., Ane Etxebarria López",
    })
    @DisplayName("II.3: anything else is no match")
    void noMatch(String given, String registered) {
        assertThat(person(given, registered)).isEqualTo(new NoMatch());
    }

    @ParameterizedTest(name = "{0} ~ {1}")
    @CsvSource({
            "Panadería Goizalde, Panadería Goizalde S.L.",
            "Goizalde Panadería S.L., Panadería Goizalde S.L.",
            "Panadería Goisalde S.L., Panadería Goizalde S.L.",
    })
    @DisplayName("II.2: companies: legal form, order and a typo")
    void closeCompany(String given, String registered) {
        assertThat(company(given, registered)).isEqualTo(new CloseMatch(registered));
    }

    @Test
    @DisplayName("a number in a company's name is never a typo")
    void numbersMatter() {
        assertThat(company("Talleres 2024 S.L.", "Talleres 2025 S.L.")).isEqualTo(new NoMatch());
    }

    @Test
    @DisplayName("a legal form alone matches nothing")
    void legalFormAlone() {
        assertThat(company("S.L.", "Panadería Goizalde S.L.")).isEqualTo(new NoMatch());
    }

    @Test
    @DisplayName("II.1 a): in a joint account one holder is enough")
    void jointAccount() {
        var holders = List.of(Holder.person("Jon Agirre Ruiz"), Holder.person("Ane Etxebarria López"));
        assertThat(PayeeNameMatcher.compare("Ane Etxebarria López", holders)).isEqualTo(new Match());
    }

    @Test
    @DisplayName("II.2: a close match never tells the other holder's name")
    void doesNotTellTheOtherHolder() {
        var holders = List.of(Holder.person("Jon Agirre Ruiz"), Holder.person("Ane Etxebarria López"));
        assertThat(PayeeNameMatcher.compare("Ane Etxebarria", holders)).isEqualTo(new CloseMatch("Ane Etxebarria López"));
    }
}
