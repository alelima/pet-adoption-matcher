package org.petadoption.guardrail;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * INPUT guardrail: removes personal data from the adopter's answer BEFORE it reaches the LLM
 * or the disk.
 *
 * Why code and not a prompt instruction ("don't keep personal data")? Because by the time the
 * prompt is read, the data has already left the machine (with an API provider) and is already
 * in the context. Asking nicely is not a security control; a deterministic filter at the
 * boundary is.
 *
 * Honest limitation: regexes catch formats (email, phone, postal code, numbered address), not
 * proper names or indirect descriptions. It is one layer, not the whole solution.
 */
public final class PiiRedactor {

    public record Result(String text, List<String> found) {
        public boolean changed() { return !found.isEmpty(); }
    }

    private record Rule(String kind, Pattern pattern) {}

    private static final List<Rule> RULES = List.of(
            new Rule("EMAIL", Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+")),
            // North American phone: 819-555-1234, (819) 555 1234, +1 819.555.1234
            new Rule("PHONE", Pattern.compile("(\\+?1[\\s.-]?)?\\(?\\d{3}\\)?[\\s.-]?\\d{3}[\\s.-]?\\d{4}")),
            // Canadian postal code: J1H 4A5
            new Rule("POSTAL_CODE", Pattern.compile("\\b[A-Za-z]\\d[A-Za-z][\\s-]?\\d[A-Za-z]\\d\\b")),
            // Numbered address: "123 rue King", "45 avenue du Parc", "12 Main Street"
            new Rule("ADDRESS", Pattern.compile(
                    "\\b\\d{1,5}[,\\s]+(rue|rua|avenue|av\\.|boulevard|boul\\.|chemin|ch\\.|route)\\s+[\\p{L}'’ .-]{2,40}"
                            + "|\\b\\d{1,5}\\s+[\\p{L}'’ .-]{2,40}\\s(street|st\\.|road|rd\\.|avenue|ave\\.)\\b",
                    Pattern.CASE_INSENSITIVE))
    );

    public Result redact(String input) {
        if (input == null) return new Result("", List.of());
        String text = input;
        List<String> found = new ArrayList<>();
        for (Rule rule : RULES) {
            var matcher = rule.pattern().matcher(text);
            if (matcher.find()) {
                found.add(rule.kind());
                text = matcher.replaceAll("[" + rule.kind() + " REMOVIDO]");
            }
        }
        return new Result(text, List.copyOf(found));
    }
}
