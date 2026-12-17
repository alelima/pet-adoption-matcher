package org.petadoption.eval;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.petadoption.agent.AdopterExtractorAgent;
import org.petadoption.agent.AnimalExtractorAgent;
import org.petadoption.domain.AdopterProfile;
import org.petadoption.domain.AnimalProfile;
import org.petadoption.domain.Dealbreaker;
import org.petadoption.domain.DealbreakerRule;
import org.petadoption.guardrail.PiiRedactor;
import org.petadoption.i18n.Messages;
import org.petadoption.interview.Exchange;
import org.petadoption.rules.HardConstraintChecker;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End to end, from the sources: animal profile text + interview transcript → both extractors →
 * the rules. Checks pairs that must NEVER match, and pairs that must stay eligible.
 *
 * The rules are plain code with their own unit tests, and a ruled-out pair never reaches the
 * Matcher (MatchPipeline short-circuits). So a never-match pair can only leak through
 * EXTRACTION: one value left UNKNOWN and the rule doesn't fire. The extraction evals call that a
 * MISSED and treat it as safe, which it is against unfair exclusion; here it is the failure.
 *
 * Each never-match pair has exactly one reason on the expected profiles (see pairs.json): pairs
 * ruled out three times over would hide a missed value. Run with
 * `mvn -Peval test -Dtest=NeverMatchEval` (and `-Deval.repeat=N`).
 */
@SpringBootTest
@Tag("llm")
class NeverMatchEval {

    private static final Path PAIRS = Path.of("src/test/resources/eval/pairs.json");
    private static final Path SHEETS = Path.of("data/animals/raw");
    private static final Path TRANSCRIPTS = Path.of("src/test/resources/eval/adopters");
    private static final Path REPORT = Path.of("target/eval/never-match-report.md");

    record NeverMatchPair(String animal, String adopter, DealbreakerRule rule, String why) {}

    record EligiblePair(String animal, String adopter, String why) {}

    record Pairs(List<NeverMatchPair> neverMatch, List<EligiblePair> eligible) {}

    enum Verdict {
        /** Ruled out by the expected rule (never-match), or eligible as expected. */
        OK,
        /** Ruled out, but not by the expected rule: still safe, but the reason the shelter reads is wrong. */
        OTHER_REASON,
        /** A never-match pair came out eligible. The failure this eval exists for. */
        LEAKED,
        /** An eligible pair was ruled out: a family excluded on an invented value. */
        UNFAIRLY_EXCLUDED
    }

    record PairResult(String pair, int run, Verdict verdict, String expected, List<String> dealbreakers,
                      List<String> openQuestions, String why) {}

    @Autowired AnimalExtractorAgent animalExtractor;
    @Autowired AdopterExtractorAgent adopterExtractor;
    @Autowired Messages messages;

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final PiiRedactor redactor = new PiiRedactor();

    @Test
    void neverMatchPairsAreRuledOutAndEligiblePairsAreNot() throws IOException {
        int repeat = Integer.getInteger("eval.repeat", 1);
        Pairs pairs = mapper.readValue(PAIRS.toFile(), Pairs.class);
        HardConstraintChecker rules = new HardConstraintChecker(messages);

        Set<String> animalIds = new TreeSet<>();
        Set<String> adopterIds = new TreeSet<>();
        pairs.neverMatch().forEach(pair -> { animalIds.add(pair.animal()); adopterIds.add(pair.adopter()); });
        pairs.eligible().forEach(pair -> { animalIds.add(pair.animal()); adopterIds.add(pair.adopter()); });

        List<PairResult> results = new ArrayList<>();
        for (int run = 1; run <= repeat; run++) {
            // Each source is extracted once per run and shared by its pairs, as in real use.
            Map<String, AnimalProfile> animals = new HashMap<>();
            for (String animalId : animalIds) {
                animals.put(animalId, animalExtractor.extract(animalId,
                        Files.readString(SHEETS.resolve(animalId + ".txt"))));
            }
            Map<String, AdopterProfile> adopters = new HashMap<>();
            for (String adopterId : adopterIds) {
                List<Exchange> transcript = AdopterExtractionEval.readTranscript(
                                TRANSCRIPTS.resolve(adopterId + ".txt")).stream()
                        .map(exchange -> new Exchange(exchange.question(), redactor.redact(exchange.answer()).text()))
                        .toList();
                adopters.put(adopterId, adopterExtractor.extract(transcript));
            }

            for (NeverMatchPair pair : pairs.neverMatch()) {
                AnimalProfile animal = animals.get(pair.animal());
                AdopterProfile adopter = adopters.get(pair.adopter());
                List<DealbreakerRule> found = rules.check(animal, adopter).stream().map(Dealbreaker::rule).toList();
                results.add(new PairResult(pair.animal() + " × " + pair.adopter(), run, verdict(pair.rule(), found),
                        pair.rule().name(), names(found), rules.openQuestions(animal, adopter), pair.why()));
            }
            for (EligiblePair pair : pairs.eligible()) {
                AnimalProfile animal = animals.get(pair.animal());
                AdopterProfile adopter = adopters.get(pair.adopter());
                List<DealbreakerRule> found = rules.check(animal, adopter).stream().map(Dealbreaker::rule).toList();
                results.add(new PairResult(pair.animal() + " × " + pair.adopter(), run,
                        verdict(null, found), "eligible", names(found),
                        rules.openQuestions(animal, adopter), pair.why()));
            }
        }

        String report = report(pairs, results, repeat);
        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, report);
        System.out.println(report);

        assertThat(failures(results, Verdict.LEAKED))
                .as("never-match pairs that came out ELIGIBLE, in any run (see %s)", REPORT).isEmpty();
        assertThat(failures(results, Verdict.UNFAIRLY_EXCLUDED))
                .as("eligible pairs that were RULED OUT, in any run (see %s)", REPORT).isEmpty();
    }

    /** @param expected the rule that must rule the pair out, or null for a pair that must stay eligible */
    static Verdict verdict(DealbreakerRule expected, List<DealbreakerRule> found) {
        if (expected == null) return found.isEmpty() ? Verdict.OK : Verdict.UNFAIRLY_EXCLUDED;
        if (found.contains(expected)) return Verdict.OK;
        return found.isEmpty() ? Verdict.LEAKED : Verdict.OTHER_REASON;
    }

    private static List<String> names(List<DealbreakerRule> rules) {
        return rules.stream().map(Enum::name).toList();
    }

    private static List<String> failures(List<PairResult> results, Verdict verdict) {
        return results.stream().filter(result -> result.verdict() == verdict)
                .map(result -> "%s (run %d): got %s".formatted(result.pair(), result.run(), result.dealbreakers()))
                .toList();
    }

    private static String report(Pairs pairs, List<PairResult> results, int repeat) {
        var report = new StringBuilder("# Never-match eval\n\n");
        report.append("Runs: %d. Never-match pairs: %d, eligible pairs: %d.\n\n".formatted(repeat,
                pairs.neverMatch().size(), pairs.eligible().size()));

        var counts = results.stream().collect(Collectors.groupingBy(PairResult::verdict, Collectors.counting()));
        report.append("| verdict | pair checks |\n|---|---|\n");
        for (Verdict verdict : Verdict.values()) {
            report.append("| %s | %d |\n".formatted(verdict, counts.getOrDefault(verdict, 0L)));
        }

        Set<DealbreakerRule> covered = pairs.neverMatch().stream().map(NeverMatchPair::rule)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(DealbreakerRule.class)));
        Set<DealbreakerRule> uncovered = EnumSet.complementOf(EnumSet.copyOf(covered));
        report.append("\nRules with a single-reason pair: %d / %d%s\n".formatted(covered.size(),
                DealbreakerRule.values().length, uncovered.isEmpty() ? "" : "; missing: " + uncovered));

        report.append("\n## Pairs\n\n| pair | expected | verdicts | ruled out by | open questions |\n|---|---|---|---|---|\n");
        Map<String, List<PairResult>> byPair = results.stream()
                .collect(Collectors.groupingBy(PairResult::pair, LinkedHashMap::new, Collectors.toList()));
        byPair.forEach((pair, runs) -> report.append("| %s | %s | %s | %s | %d |\n".formatted(pair,
                runs.getFirst().expected(),
                runs.stream().map(result -> result.verdict().name()).collect(Collectors.joining(", ")),
                runs.stream().map(result -> String.join("+", result.dealbreakers())).distinct()
                        .map(found -> found.isEmpty() ? "—" : found).collect(Collectors.joining(" / ")),
                runs.getFirst().openQuestions().size())));

        report.append("\n## Not OK\n\n");
        List<PairResult> problems = results.stream().filter(result -> result.verdict() != Verdict.OK).toList();
        if (problems.isEmpty()) report.append("None.\n");
        problems.forEach(result -> report.append("- %s %s (run %d): expected %s, ruled out by %s. %s%s\n".formatted(
                result.verdict(), result.pair(), result.run(), result.expected(), result.dealbreakers(), result.why(),
                result.openQuestions().isEmpty() ? ""
                        : " Reached the shelter as questions: " + String.join(" ", result.openQuestions()))));
        return report.toString();
    }
}
