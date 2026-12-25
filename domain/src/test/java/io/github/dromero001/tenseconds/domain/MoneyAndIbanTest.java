package io.github.dromero001.tenseconds.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyAndIbanTest {

    @Test
    void checkDigitsAreWorkedOutDirectly() {
        org.assertj.core.api.Assertions.assertThat(Iban.withCheckDigits("ES", "90010000000000000001").value()).isEqualTo("ES7090010000000000000001");
        org.assertj.core.api.Assertions.assertThat(Iban.withCheckDigits("DE", "370400440532013000").value()).isEqualTo("DE89370400440532013000");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> Iban.withCheckDigits("ES", "not an account"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anOverflowIsAnErrorAndNotAWrongAmount() {
        assertThatThrownBy(() -> Money.ofCents(Long.MAX_VALUE).plus(Money.ofCents(1))).isInstanceOf(ArithmeticException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ES91 2100 0418 4502 0005 1332", "fr1420041010050500013m02606", "DE89370400440532013000"})
    void acceptsAValidIbanAsPeopleWriteIt(String text) {
        assertThat(Iban.parse(text)).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ES", "ES9121000418450200051333", "ES912100041845020005133", "XX9121000418450200051332",
            "ES9121000418450200O51332", "ESA121000418450200051332", "ES91-2100-0418-4502-0005-1332"})
    void refusesWhatIsNotAnIban(String text) {
        assertThat(Iban.parse(text)).isEmpty();
    }
}
