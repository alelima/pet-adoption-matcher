package org.petadoption.guardrail;

import org.petadoption.domain.Evidence;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * OUTPUT guardrail, shared by both extractors (profile text → animal, transcript → adopter).
 *
 * 1. verify: every quote must appear verbatim in the source. An invented quote is a sign of
 *    hallucination: it is removed and reported.
 * 2. missing: critical fields WITHOUT any valid quote. A value that isn't backed by anything
 *    that was said is suspicious (exactly what happened when "Luna" turned into a cat).
 *
 * We don't fix the profile silently: we return what we found, and the caller decides
 * (warn, ask for human confirmation, have the Reviewer look at it).
 */
public final class EvidenceVerifier {

    public record Result(List<Evidence> valid, List<String> problems) {}

    public Result verify(List<Evidence> evidence, String source, Set<String> criticalFields) {
        List<String> problems = new ArrayList<>();
        String haystack = normalize(source);
        List<Evidence> valid = evidence == null ? List.of() : evidence.stream()
                .filter(item -> {
                    boolean found = item.quote() != null && !item.quote().isBlank()
                            && haystack.contains(normalize(item.quote()));
                    if (!found) problems.add("quote not found in the source (field %s): \"%s\""
                            .formatted(item.field(), item.quote()));
                    return found;
                })
                .toList();

        Set<String> supported = valid.stream().map(Evidence::field).collect(Collectors.toSet());
        criticalFields.stream().sorted()
                .filter(field -> !supported.contains(field))
                .forEach(field -> problems.add("critical field without evidence in the source: " + field));
        return new Result(valid, problems);
    }

    /** Ignores case, punctuation and whitespace: "SANS CHIEN." matches "sans chien". */
    static String normalize(String text) {
        return text.toLowerCase().replaceAll("[\\s\\p{Punct}’«»]+", " ").trim();
    }
}
