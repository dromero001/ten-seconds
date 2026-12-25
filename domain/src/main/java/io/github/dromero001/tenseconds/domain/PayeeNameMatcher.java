package io.github.dromero001.tenseconds.domain;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Compares the name the payer wrote with the holders of the account, following the EPC recommendations (EPC288-23 v1.0).
 * They leave the details of a close match to each bank; ours are marked "our choice".
 */
public final class PayeeNameMatcher {

    private static final Set<String> TITLES = Set.of("dr", "dra", "mr", "mrs", "ms", "sr", "sra", "mme", "mlle");
    private static final Set<String> LEGAL_FORMS =
            Set.of("sl", "slu", "sa", "sau", "sll", "scoop", "coop", "sarl", "sas", "gmbh", "ltd", "srl", "spa", "bv");
    private static final int SHORTEST_WORD_WITH_A_TYPO = 4;

    private PayeeNameMatcher() {
    }

    /** The best answer among the holders. On a close match only that holder's name is told, never the others' (II.2). */
    public static VerificationResult compare(String given, List<Holder> holders) {
        VerificationResult best = new VerificationResult.NoMatch();
        for (Holder holder : holders) {
            Closeness closeness = compare(given, holder);
            if (closeness == Closeness.SAME) {
                return new VerificationResult.Match();
            }
            if (closeness == Closeness.CLOSE && best instanceof VerificationResult.NoMatch) {
                best = new VerificationResult.CloseMatch(holder.name());
            }
        }
        return best;
    }

    private enum Closeness { SAME, CLOSE, DIFFERENT }

    private static Closeness compare(String givenText, Holder holder) {
        Closeness best = Closeness.DIFFERENT;
        // ö may be written o or oe (II.0): both spellings of each name are tried
        for (List<String> given : spellings(givenText)) {
            for (List<String> registered : spellings(holder.name())) {
                if (given.isEmpty() || registered.isEmpty()) {
                    return Closeness.DIFFERENT;
                }
                if (given.equals(registered)) {
                    return Closeness.SAME;
                }
                boolean close = holder.kind() == Holder.Kind.PERSON
                        ? isClosePerson(given, registered) : isCloseCompany(given, registered);
                if (close) {
                    best = Closeness.CLOSE;
                }
            }
        }
        return best;
    }

    private static boolean isClosePerson(List<String> given, List<String> registered) {
        return hasOneTypo(given, registered)                          // II.2, people, a) and b)
                || soundTheSame(given, registered)                    // d)
                || isInitialAndSurnames(given, registered)            // c)
                || sameWordsInAnotherOrder(given, registered)         // our choice: "Etxebarria Lopez Ane"
                || leavesOutTheSecondSurname(given, registered);      // our choice: usual in Spain
    }

    private static boolean isCloseCompany(List<String> given, List<String> registered) {
        List<String> givenCore = withoutLegalForm(given);
        List<String> registeredCore = withoutLegalForm(registered);
        return hasOneTypo(given, registered)                          // II.2, companies, a) and b)
                || sameWordsInAnotherOrder(given, registered)         // c)
                || !givenCore.isEmpty() && givenCore.equals(registeredCore)   // d) abbreviated: the legal form
                || soundTheSame(given, registered);                   // e)
    }

    /** Clean-up before comparing (II.0): case, accents, punctuation and titles. */
    private static List<List<String>> spellings(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        String plain = lower.replace("ø", "o").replace("æ", "a").replace("ß", "ss").replace("đ", "d").replace("ł", "l");
        String expanded = Normalizer.normalize(lower, Normalizer.Form.NFC).replace("ö", "oe").replace("ø", "oe")
                .replace("ä", "ae").replace("æ", "ae").replace("ü", "ue").replace("å", "aa").replace("ß", "ss");
        List<String> first = words(plain);
        List<String> second = words(expanded);
        return first.equals(second) ? List.of(first) : List.of(first, second);
    }

    private static List<String> words(String text) {
        StringBuilder clean = new StringBuilder();
        Normalizer.normalize(text, Normalizer.Form.NFD).codePoints().forEach(c -> {
            if (Character.isLetterOrDigit(c)) {
                clean.appendCodePoint(c);
            } else if (Character.isWhitespace(c) || c == '-') {
                clean.append(' ');
            }
        });
        List<String> words = new ArrayList<>(Arrays.stream(clean.toString().split(" ")).filter(w -> !w.isEmpty()).toList());
        while (words.size() > 1 && TITLES.contains(words.getFirst())) {
            words.removeFirst();
        }
        return List.copyOf(words);
    }

    private static boolean hasOneTypo(List<String> given, List<String> registered) {
        if (given.size() != registered.size()) {
            return false;
        }
        int typos = 0;
        for (int i = 0; i < given.size(); i++) {
            String a = given.get(i);
            String b = registered.get(i);
            if (!a.equals(b)) {
                if (Math.min(a.length(), b.length()) < SHORTEST_WORD_WITH_A_TYPO || hasDigit(a) || hasDigit(b)
                        || !isOneEditAway(a, b)) {
                    return false;
                }
                typos++;
            }
        }
        return typos == 1;
    }

    private static boolean hasDigit(String word) {
        return word.chars().anyMatch(Character::isDigit);
    }

    /** One letter added, missing or changed, or two neighbours swapped. */
    static boolean isOneEditAway(String a, String b) {
        int start = 0;
        while (start < a.length() && start < b.length() && a.charAt(start) == b.charAt(start)) {
            start++;
        }
        int endA = a.length();
        int endB = b.length();
        while (endA > start && endB > start && a.charAt(endA - 1) == b.charAt(endB - 1)) {
            endA--;
            endB--;
        }
        String left = a.substring(start, endA);
        String right = b.substring(start, endB);
        return left.length() + right.length() > 0 && left.length() <= 1 && right.length() <= 1
                || left.length() == 2 && right.length() == 2
                && left.charAt(0) == right.charAt(1) && left.charAt(1) == right.charAt(0);
    }

    /** Spellings that sound the same in Spanish and Basque: Etxebarria and Echevarría. */
    private static boolean soundTheSame(List<String> given, List<String> registered) {
        return sounds(given).equals(sounds(registered));
    }

    private static List<String> sounds(List<String> words) {
        return words.stream().map(w -> w.replace("tx", "ch").replace("v", "b").replace("qu", "k").replace("ph", "f")
                .replace("y", "i")).toList();
    }

    private static boolean isInitialAndSurnames(List<String> given, List<String> registered) {
        return given.size() >= 2 && given.getFirst().length() == 1
                && registered.getFirst().startsWith(given.getFirst())
                && given.subList(1, given.size()).equals(registered.subList(1, registered.size()));
    }

    private static boolean sameWordsInAnotherOrder(List<String> given, List<String> registered) {
        return given.size() > 1 && given.stream().sorted().toList().equals(registered.stream().sorted().toList());
    }

    private static boolean leavesOutTheSecondSurname(List<String> given, List<String> registered) {
        return given.size() >= 2 && registered.size() == given.size() + 1
                && registered.subList(0, given.size()).equals(given);
    }

    private static List<String> withoutLegalForm(List<String> words) {
        return words.stream().filter(w -> !LEGAL_FORMS.contains(w)).collect(Collectors.toUnmodifiableList());
    }
}
