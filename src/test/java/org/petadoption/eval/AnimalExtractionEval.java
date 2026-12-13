package org.petadoption.eval;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.petadoption.agent.AnimalExtractorAgent;
import org.petadoption.domain.AnimalProfile;
import org.petadoption.domain.EvidenceRequired;
import org.petadoption.guardrail.EvidenceCoherence;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Extraction eval: runs the REAL extractor (Ollama) on every case in eval/animals and compares
 * the decision fields with hand-written expected values.
 *
 * Not a unit test: it needs a model, takes minutes, and its job is to MEASURE. Run it with
 * `mvn -Peval test`; plain `mvn verify` (and CI) excludes the "llm" tag. While tuning a prompt,
 * run only some cases with `-Deval.cases=flocon,biscuit`; run them all before a pull request.
 *
 * Errors are not all equal:
 * - MISSED: the model said UNKNOWN where the profile states a value. Safe: UNKNOWN never rules
 *   out a pair, it becomes a question for the shelter. Reported only.
 * - WRONG: the model stated a value that differs from the expected one, or invented a value
 *   where the profile is silent. On an @EvidenceRequired field, that value alone can rule out
 *   (or wrongly keep) a pair without anyone reading it: the eval FAILS. On other fields it
 *   skews the Matcher's score: reported only.
 */
@SpringBootTest
@Tag("llm")
class AnimalExtractionEval {

    private static final Path CASES = Path.of("src/test/resources/eval/animals");
    private static final Path SHEETS = Path.of("data/animals/raw");
    private static final Path REPORT = Path.of("target/eval/extraction-report.md");

    private static final Set<String> DEALBREAKER_FIELDS = Arrays.stream(AnimalProfile.class.getRecordComponents())
            .filter(component -> component.isAnnotationPresent(EvidenceRequired.class))
            .map(component -> component.getName())
            .collect(Collectors.toSet());

    enum Outcome { OK, MISSED, WRONG }

    record FieldResult(String caseId, String field, String expected, String actual, Outcome outcome, String note) {
        boolean dangerous() {
            return outcome == Outcome.WRONG && DEALBREAKER_FIELDS.contains(field);
        }
    }

    @Autowired AnimalExtractorAgent extractor;

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void extractionMatchesTheExpectedValues() throws IOException {
        List<FieldResult> results = new ArrayList<>();
        Map<String, String> caseNotes = new TreeMap<>();

        for (Path caseFile : caseFiles()) {
            String caseId = caseFile.getFileName().toString().replace(".json", "");
            JsonNode testCase = mapper.readTree(caseFile.toFile());
            String sheet = Files.readString(SHEETS.resolve(caseId + ".txt"));

            AnimalProfile profile = extractor.extract(caseId, sheet);
            JsonNode actual = mapper.valueToTree(profile);

            for (var entry : testCase.get("expected").properties()) {
                String field = entry.getKey();
                JsonNode expectedValue = entry.getValue();
                JsonNode actualValue = actual.get(field);
                String note = testCase.path("notes").path(field).asString("");
                results.add(new FieldResult(caseId, field, expectedValue.toString(), String.valueOf(actualValue),
                        compare(expectedValue, actualValue), note));
            }
            var evidenceProblems = EvidenceCoherence.check(profile, profile.evidence());
            caseNotes.put(caseId, "%d quotes%s".formatted(profile.evidence().size(),
                    evidenceProblems.isEmpty() ? "" : "; evidence: " + String.join("; ", evidenceProblems)));
        }

        String report = report(results, caseNotes);
        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, report);
        System.out.println(report);

        assertThat(results.stream().filter(FieldResult::dangerous).map(this::describe).toList())
                .as("WRONG values on dealbreaker fields (see %s)", REPORT)
                .isEmpty();
    }

    /** A value is UNKNOWN when it claims nothing: the enum UNKNOWN or a status of UNKNOWN. */
    private static boolean isUnknown(JsonNode value) {
        if (value == null || value.isNull()) return true;
        if (value.isString()) return value.asString().equals("UNKNOWN");
        return value.path("status").asString("").equals("UNKNOWN");
    }

    static Outcome compare(JsonNode expected, JsonNode actual) {
        if (expected.equals(actual)) return Outcome.OK;
        if (!isUnknown(expected) && isUnknown(actual)) return Outcome.MISSED;
        return Outcome.WRONG;
    }

    private String describe(FieldResult result) {
        return "%s.%s: expected %s, got %s%s".formatted(result.caseId(), result.field(), result.expected(),
                result.actual(), result.note().isEmpty() ? "" : " (" + result.note() + ")");
    }

    private String report(List<FieldResult> results, Map<String, String> caseNotes) {
        var counts = results.stream().collect(Collectors.groupingBy(FieldResult::outcome, Collectors.counting()));
        long dealbreakerTotal = results.stream().filter(result -> DEALBREAKER_FIELDS.contains(result.field())).count();
        long dealbreakerOk = results.stream()
                .filter(result -> DEALBREAKER_FIELDS.contains(result.field()) && result.outcome() == Outcome.OK).count();

        var report = new StringBuilder("# Extraction eval\n\n");
        String selection = System.getProperty("eval.cases", "");
        if (!selection.isBlank()) report.append("Partial run: eval.cases=%s\n\n".formatted(selection));
        report.append("| | count |\n|---|---|\n");
        report.append("| fields checked | %d |\n".formatted(results.size()));
        for (Outcome outcome : Outcome.values()) {
            report.append("| %s | %d |\n".formatted(outcome, counts.getOrDefault(outcome, 0L)));
        }
        report.append("| dealbreaker fields correct | %d / %d |\n\n".formatted(dealbreakerOk, dealbreakerTotal));

        report.append("## Cases\n\n");
        caseNotes.forEach((caseId, note) -> report.append("- **%s**: %s\n".formatted(caseId, note)));

        var problems = results.stream().filter(result -> result.outcome() != Outcome.OK).toList();
        report.append("\n## Not OK\n\n");
        if (problems.isEmpty()) report.append("None.\n");
        for (FieldResult result : problems) {
            report.append("- %s%s: %s\n".formatted(result.outcome(), result.dangerous() ? " (dealbreaker)" : "",
                    describe(result)));
        }
        return report.toString();
    }

    private static List<Path> caseFiles() throws IOException {
        Set<String> selected = Arrays.stream(System.getProperty("eval.cases", "").split(","))
                .map(String::trim).filter(name -> !name.isEmpty()).collect(Collectors.toSet());
        List<Path> files;
        try (Stream<Path> listing = Files.list(CASES)) {
            files = listing.filter(file -> file.toString().endsWith(".json")).sorted().toList();
        }
        if (selected.isEmpty()) return files;
        List<Path> chosen = files.stream()
                .filter(file -> selected.contains(file.getFileName().toString().replace(".json", "")))
                .toList();
        assertThat(chosen).as("eval.cases=%s matches no case in %s", selected, CASES).hasSize(selected.size());
        return chosen;
    }
}
