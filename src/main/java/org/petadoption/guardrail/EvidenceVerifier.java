package org.petadoption.guardrail;

import org.petadoption.domain.Evidence;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Guardrail de SAÍDA, compartilhado pelos dois extratores (ficha → animal, transcrição → adotante).
 *
 * 1. verify: toda citação precisa existir literalmente na fonte. Citação inventada é sinal de
 *    alucinação: é removida e reportada.
 * 2. missing: campos críticos SEM nenhuma citação válida. Um valor que não se apoia em nada do
 *    que foi dito é suspeito (foi exatamente o caso de "Luna" virar gato).
 *
 * Não corrigimos o perfil em silêncio: devolvemos o que achamos, e quem chama decide
 * (avisar, pedir confirmação humana, mandar o Revisor olhar).
 */
public final class EvidenceVerifier {

    public record Result(List<Evidence> valid, List<String> problems) {}

    public Result verify(List<Evidence> evidence, String source, Set<String> criticalFields) {
        List<String> problems = new ArrayList<>();
        String haystack = normalize(source);
        List<Evidence> valid = evidence == null ? List.of() : evidence.stream()
                .filter(e -> {
                    boolean ok = e.quote() != null && !e.quote().isBlank()
                            && haystack.contains(normalize(e.quote()));
                    if (!ok) problems.add("citação não encontrada na fonte (campo %s): \"%s\""
                            .formatted(e.field(), e.quote()));
                    return ok;
                })
                .toList();

        Set<String> supported = valid.stream().map(Evidence::field).collect(Collectors.toSet());
        criticalFields.stream().sorted()
                .filter(f -> !supported.contains(f))
                .forEach(f -> problems.add("campo crítico sem evidência na fonte: " + f));
        return new Result(valid, problems);
    }

    /** Ignora caixa, pontuação e espaços: "SANS CHIEN." casa com "sans chien". */
    static String normalize(String s) {
        return s.toLowerCase().replaceAll("[\\s\\p{Punct}’«»]+", " ").trim();
    }
}
