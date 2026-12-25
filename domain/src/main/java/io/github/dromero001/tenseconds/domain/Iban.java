package io.github.dromero001.tenseconds.domain;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** An IBAN with the right length for its country and the right check digits (ISO 13616, ISO 7064 MOD 97-10). */
public record Iban(String value) {

    private static final Map<String, Integer> LENGTHS = Map.ofEntries(
            Map.entry("AT", 20), Map.entry("BE", 16), Map.entry("BG", 22), Map.entry("CY", 28), Map.entry("CZ", 24),
            Map.entry("DE", 22), Map.entry("DK", 18), Map.entry("EE", 20), Map.entry("ES", 24), Map.entry("FI", 18),
            Map.entry("FR", 27), Map.entry("GR", 27), Map.entry("HR", 21), Map.entry("HU", 28), Map.entry("IE", 22),
            Map.entry("IT", 27), Map.entry("LT", 20), Map.entry("LU", 20), Map.entry("LV", 21), Map.entry("MT", 31),
            Map.entry("NL", 18), Map.entry("PL", 28), Map.entry("PT", 25), Map.entry("RO", 24), Map.entry("SE", 24),
            Map.entry("SI", 19), Map.entry("SK", 24));

    public Iban {
        if (!isValid(value)) {
            throw new IllegalArgumentException("not a valid IBAN");
        }
    }

    /** Accepts spaces and lower case, as people write it. Empty if it is not a valid IBAN of a known country. */
    public static Optional<Iban> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String compact = text.replace(" ", "").toUpperCase(Locale.ROOT);
        return isValid(compact) ? Optional.of(new Iban(compact)) : Optional.empty();
    }

    /** Works out the two check digits for a country and the national part of the account number (ISO 7064: 98 minus the remainder). */
    public static Iban withCheckDigits(String country, String nationalPart) {
        String candidate = country + "00" + nationalPart;
        if (!candidate.chars().allMatch(Iban::isDigitOrCapital)) {
            throw new IllegalArgumentException("not a national account number of " + country);
        }
        int check = 98 - mod97(nationalPart + country + "00");
        return parse(country + (check < 10 ? "0" : "") + check + nationalPart)
                .orElseThrow(() -> new IllegalArgumentException("not a national account number of " + country));
    }

    private static boolean isValid(String iban) {
        if (iban == null || iban.length() < 5 || !iban.chars().allMatch(Iban::isDigitOrCapital)) {
            return false;
        }
        Integer length = LENGTHS.get(iban.substring(0, 2));
        if (length == null || iban.length() != length || !isDigit(iban.charAt(2)) || !isDigit(iban.charAt(3))) {
            return false;
        }
        return mod97(iban.substring(4) + iban.substring(0, 4)) == 1;
    }

    /** ISO 7064 MOD 97-10 over the rearranged IBAN, letters as two digits each, without building the big number. */
    private static int mod97(String rearranged) {
        int remainder = 0;
        for (int i = 0; i < rearranged.length(); i++) {
            int digit = Character.digit(rearranged.charAt(i), 36);
            remainder = (remainder * (digit > 9 ? 100 : 10) + digit) % 97;
        }
        return remainder;
    }

    private static boolean isDigitOrCapital(int c) {
        return isDigit(c) || (c >= 'A' && c <= 'Z');
    }

    private static boolean isDigit(int c) {
        return c >= '0' && c <= '9';
    }

    @Override
    public String toString() {
        return value;
    }
}
