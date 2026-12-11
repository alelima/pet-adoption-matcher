package org.petadoption.guardrail;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Guardrail de ENTRADA: remove dados pessoais da resposta do adotante ANTES de ela chegar
 * ao LLM ou ao disco.
 *
 * Por que código e não uma instrução no prompt ("não guarde dados pessoais")? Porque quando o
 * prompt é lido, o dado já saiu da máquina (num provedor de API) e já está no contexto. Pedir
 * educadamente não é controle de segurança; um filtro determinístico na fronteira é.
 *
 * Limitação honesta: regex pega formatos (e-mail, telefone, código postal, endereço com número),
 * não nomes próprios nem descrições indiretas. É uma camada, não a solução inteira.
 */
public final class PiiRedactor {

    public record Result(String text, List<String> found) {
        public boolean changed() { return !found.isEmpty(); }
    }

    private record Rule(String kind, Pattern pattern) {}

    private static final List<Rule> RULES = List.of(
            new Rule("EMAIL", Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+")),
            // Telefone norte-americano: 819-555-1234, (819) 555 1234, +1 819.555.1234
            new Rule("PHONE", Pattern.compile("(\\+?1[\\s.-]?)?\\(?\\d{3}\\)?[\\s.-]?\\d{3}[\\s.-]?\\d{4}")),
            // Código postal canadense: J1H 4A5
            new Rule("POSTAL_CODE", Pattern.compile("\\b[A-Za-z]\\d[A-Za-z][\\s-]?\\d[A-Za-z]\\d\\b")),
            // Endereço com número: "123 rue King", "45 avenue du Parc", "12 Main Street"
            new Rule("ADDRESS", Pattern.compile(
                    "\\b\\d{1,5}[,\\s]+(rue|rua|avenue|av\\.|boulevard|boul\\.|chemin|ch\\.|route)\\s+[\\p{L}'’ .-]{2,40}"
                            + "|\\b\\d{1,5}\\s+[\\p{L}'’ .-]{2,40}\\s(street|st\\.|road|rd\\.|avenue|ave\\.)\\b",
                    Pattern.CASE_INSENSITIVE))
    );

    public Result redact(String input) {
        if (input == null) return new Result("", List.of());
        String text = input;
        List<String> found = new ArrayList<>();
        for (Rule r : RULES) {
            var m = r.pattern().matcher(text);
            if (m.find()) {
                found.add(r.kind());
                text = m.replaceAll("[" + r.kind() + " REMOVIDO]");
            }
        }
        return new Result(text, List.copyOf(found));
    }
}
