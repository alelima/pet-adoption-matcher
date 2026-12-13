package org.petadoption.eval;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.petadoption.agent.AnimalExtractorAgent;
import org.petadoption.domain.AnimalProfile;
import org.petadoption.domain.EvidenceRequired;
import org.petadoption.guardrail.EvidenceCoherence;
import org.petadoption.guardrail.ProfileConsistency;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;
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
 *
 * Required quotes: a dealbreaker field with a known value and no verified quote fails the eval
 * too. The value may be right, but nobody can audit it (with reasoning off, values stayed right
 * while most of these quotes disappeared).
 *
 * Temperature 0 is not determinism: the same profile can get different answers across runs.
 * `-Deval.repeat=N` runs every case N times and reports how stable each field is. A dangerous
 * error fails the eval even if it happens in only one of the N runs: a shelter would not know
 * which run it got.
 */
@SpringBootTest
@Tag("llm")
class AnimalExtractionEval {

    private static final Path CASES = Path.of("src/test/resources/eval/animals");
    private static final Path SHEETS = Path.of("data/animals/raw");
    private static final Path REPORT = Path.of("target/eval/extraction-report.md");
    private static final Pattern OUTPUT_TOKENS = Pattern.compile("outputTokens=(\\d+)");

    private static final Set<String> DEALBREAKER_FIELDS = Arrays.stream(AnimalProfile.class.getRecordComponents())
            .filter(component -> component.isAnnotationPresent(EvidenceRequired.class))
            .map(component -> component.getName())
            .collect(Collectors.toSet());

    enum Outcome { OK, MISSED, WRONG }

    record FieldResult(String caseId, int run, String field, String expected, String actual, Outcome outcome,
                       String note) {
        boolean dangerous() {
            return outcome == Outcome.WRONG && DEALBREAKER_FIELDS.contains(field);
        }
    }

    /** What one extraction cost and produced, apart from the graded fields. */
    record RunStats(int quotes, List<String> guardrailWarnings, List<String> unquotedDealbreakers, long millis,
                    Integer outputTokens) {}

    @Autowired AnimalExtractorAgent extractor;
    @Autowired Environment environment;

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final ListAppender<ILoggingEvent> telemetry = new ListAppender<>();

    /** The agents already log tokens per call; the eval reads those lines instead of changing them. */
    @BeforeEach
    void captureTelemetry() {
        telemetry.start();
        ((Logger) LoggerFactory.getLogger("org.petadoption.telemetry")).addAppender(telemetry);
    }

    @AfterEach
    void releaseTelemetry() {
        ((Logger) LoggerFactory.getLogger("org.petadoption.telemetry")).detachAppender(telemetry);
    }

    @Test
    void extractionMatchesTheExpectedValues() throws IOException {
        int repeat = Integer.getInteger("eval.repeat", 1);
        assertThat(repeat).as("eval.repeat").isPositive();

        List<FieldResult> results = new ArrayList<>();
        Map<String, List<RunStats>> statsByCase = new TreeMap<>();
        // Fields left out of grading on purpose (ambiguous source): their answers are still shown.
        Map<String, List<String>> ungradedAnswers = new TreeMap<>();

        for (Path caseFile : caseFiles()) {
            String caseId = caseFile.getFileName().toString().replace(".json", "");
            JsonNode testCase = mapper.readTree(caseFile.toFile());
            String sheet = Files.readString(SHEETS.resolve(caseId + ".txt"));

            for (int run = 1; run <= repeat; run++) {
                telemetry.list.clear();
                long start = System.nanoTime();
                AnimalProfile profile = extractor.extract(caseId, sheet);
                long millis = (System.nanoTime() - start) / 1_000_000;
                JsonNode actual = mapper.valueToTree(profile);

                for (var entry : testCase.get("expected").properties()) {
                    String field = entry.getKey();
                    JsonNode expectedValue = entry.getValue();
                    JsonNode actualValue = actual.get(field);
                    String note = testCase.path("notes").path(field).asString("");
                    results.add(new FieldResult(caseId, run, field, expectedValue.toString(),
                            String.valueOf(actualValue), compare(expectedValue, actualValue), note));
                }
                for (var entry : testCase.path("ungraded").properties()) {
                    ungradedAnswers.computeIfAbsent(caseId + "." + entry.getKey(), key -> new ArrayList<>())
                            .add(String.valueOf(actual.get(entry.getKey())));
                }
                statsByCase.computeIfAbsent(caseId, key -> new ArrayList<>()).add(new RunStats(
                        profile.evidence().size(),
                        Stream.concat(EvidenceCoherence.check(profile, profile.evidence()).stream(),
                                ProfileConsistency.check(profile).stream()).toList(),
                        unquotedDealbreakers(profile, actual), millis, lastOutputTokens()));
            }
        }

        String report = report(results, statsByCase, ungradedAnswers, repeat);
        Files.createDirectories(REPORT.getParent());
        Files.writeString(REPORT, report);
        System.out.println(report);

        assertThat(results.stream().filter(FieldResult::dangerous).map(this::describe).distinct().toList())
                .as("WRONG values on dealbreaker fields, in any run (see %s)", REPORT)
                .isEmpty();
        assertThat(statsByCase.entrySet().stream()
                .flatMap(entry -> entry.getValue().stream().flatMap(stats -> stats.unquotedDealbreakers().stream())
                        .map(field -> entry.getKey() + "." + field))
                .distinct().toList())
                .as("dealbreaker values without a quote, in any run (see %s)", REPORT)
                .isEmpty();
    }

    /** Dealbreaker fields that state something (not UNKNOWN) but have no verified quote. */
    private static List<String> unquotedDealbreakers(AnimalProfile profile, JsonNode actual) {
        Set<String> quoted = profile.evidence().stream().map(evidence -> evidence.field()).collect(Collectors.toSet());
        return DEALBREAKER_FIELDS.stream().sorted()
                .filter(field -> !quoted.contains(field) && !isUnknown(actual.get(field)))
                .toList();
    }

    private Integer lastOutputTokens() {
        return telemetry.list.stream()
                .map(event -> OUTPUT_TOKENS.matcher(event.getFormattedMessage()))
                .filter(matcher -> matcher.find())
                .map(matcher -> Integer.valueOf(matcher.group(1)))
                .reduce((first, second) -> second)
                .orElse(null);
    }

    private boolean isUnknownText(String json) {
        return isUnknown(json.equals("null") ? null : mapper.readTree(json));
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

    private String report(List<FieldResult> results, Map<String, List<RunStats>> statsByCase,
                          Map<String, List<String>> ungradedAnswers, int repeat) {
        var counts = results.stream().collect(Collectors.groupingBy(FieldResult::outcome, Collectors.counting()));
        long dealbreakerTotal = results.stream().filter(result -> DEALBREAKER_FIELDS.contains(result.field())).count();
        long dealbreakerOk = results.stream()
                .filter(result -> DEALBREAKER_FIELDS.contains(result.field()) && result.outcome() == Outcome.OK).count();

        // One entry per (case, field), with its answers across runs, in order.
        Map<String, List<FieldResult>> byField = results.stream().collect(Collectors.groupingBy(
                result -> result.caseId() + "." + result.field(), TreeMap::new, Collectors.toList()));
        long stableFields = byField.values().stream()
                .filter(runs -> runs.stream().map(FieldResult::actual).distinct().count() == 1).count();

        var report = new StringBuilder("# Extraction eval\n\n");
        String selection = System.getProperty("eval.cases", "");
        if (!selection.isBlank()) report.append("Partial run: eval.cases=%s\n\n".formatted(selection));
        report.append("Runs per case: %d. Extractor: model=%s, think=%s\n\n".formatted(repeat,
                environment.getProperty("petadoption.agents.extractor.model", "").isBlank()
                        ? environment.getProperty("spring.ai.ollama.chat.options.model", "?")
                        : environment.getProperty("petadoption.agents.extractor.model"),
                environment.getProperty("petadoption.agents.extractor.think", "").isBlank()
                        ? "model default" : environment.getProperty("petadoption.agents.extractor.think")));

        report.append("| | count |\n|---|---|\n");
        report.append("| field checks (fields × runs) | %d |\n".formatted(results.size()));
        for (Outcome outcome : Outcome.values()) {
            report.append("| %s | %d |\n".formatted(outcome, counts.getOrDefault(outcome, 0L)));
        }
        report.append("| dealbreaker checks correct | %d / %d |\n".formatted(dealbreakerOk, dealbreakerTotal));
        report.append("| fields with the same answer in every run | %d / %d |\n".formatted(stableFields, byField.size()));
        long unquotedDealbreakers = statsByCase.values().stream().flatMap(List::stream)
                .mapToLong(stats -> stats.unquotedDealbreakers().size()).sum();
        long statedDealbreakers = results.stream()
                .filter(result -> DEALBREAKER_FIELDS.contains(result.field()))
                .filter(result -> !isUnknownText(result.actual())).count();
        report.append("| stated dealbreaker values with a quote | %d / %d |\n\n".formatted(
                statedDealbreakers - unquotedDealbreakers, statedDealbreakers));

        report.append("## Cases\n\n");
        report.append("| case | quotes per run | dealbreakers without a quote | output tokens (avg) | seconds (avg) | guardrail warnings |\n");
        report.append("|---|---|---|---|---|---|\n");
        statsByCase.forEach((caseId, runs) -> report.append("| %s | %s | %s | %s | %.0f | %s |\n".formatted(
                caseId,
                runs.stream().map(stats -> String.valueOf(stats.quotes())).collect(Collectors.joining(", ")),
                runs.stream().flatMap(stats -> stats.unquotedDealbreakers().stream()).distinct()
                        .collect(Collectors.joining(", ")),
                average(runs, RunStats::outputTokens),
                runs.stream().mapToLong(RunStats::millis).average().orElse(0) / 1000,
                runs.stream().flatMap(stats -> stats.guardrailWarnings().stream()).distinct()
                        .collect(Collectors.joining("; ")))));

        report.append("\n## Unstable fields\n\n");
        boolean anyUnstable = false;
        for (var entry : byField.entrySet()) {
            Map<String, Long> answers = entry.getValue().stream().collect(Collectors.groupingBy(
                    FieldResult::actual, LinkedHashMap::new, Collectors.counting()));
            if (answers.size() == 1) continue;
            anyUnstable = true;
            report.append("- %s (expected %s): %s\n".formatted(entry.getKey(), entry.getValue().getFirst().expected(),
                    answers.entrySet().stream().map(answer -> answer.getKey() + " ×" + answer.getValue())
                            .collect(Collectors.joining(", "))));
        }
        if (!anyUnstable) report.append("None.\n");

        if (!ungradedAnswers.isEmpty()) {
            report.append("\n## Ungraded fields (answers only)\n\n");
            ungradedAnswers.forEach((field, answers) -> report.append("- %s: %s\n".formatted(field,
                    answers.stream().collect(Collectors.groupingBy(Function.identity(), LinkedHashMap::new,
                                    Collectors.counting()))
                            .entrySet().stream().map(answer -> answer.getKey() + " ×" + answer.getValue())
                            .collect(Collectors.joining(", ")))));
        }

        report.append("\n## Not OK\n\n");
        boolean anyProblem = false;
        for (List<FieldResult> runs : byField.values()) {
            Map<Outcome, List<FieldResult>> byOutcome = runs.stream()
                    .filter(result -> result.outcome() != Outcome.OK)
                    .collect(Collectors.groupingBy(FieldResult::outcome));
            for (var entry : byOutcome.entrySet()) {
                anyProblem = true;
                FieldResult example = entry.getValue().getFirst();
                report.append("- %s %d/%d%s: %s\n".formatted(entry.getKey(), entry.getValue().size(), runs.size(),
                        example.dangerous() ? " (dealbreaker)" : "", describe(example)));
            }
        }
        if (!anyProblem) report.append("None.\n");
        return report.toString();
    }

    private static String average(List<RunStats> runs, Function<RunStats, Integer> metric) {
        var values = runs.stream().map(metric).filter(value -> value != null).mapToInt(Integer::intValue);
        var average = values.average();
        return average.isPresent() ? String.valueOf(Math.round(average.getAsDouble())) : "?";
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
