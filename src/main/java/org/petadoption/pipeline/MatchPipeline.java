package org.petadoption.pipeline;

import org.petadoption.i18n.Messages;
import org.petadoption.agent.AnimalExtractorAgent;
import org.petadoption.agent.MatcherAgent;
import org.petadoption.agent.ReviewerAgent;
import org.petadoption.domain.Enums.ReviewStatus;
import org.petadoption.domain.*;
import org.petadoption.rules.HardConstraintChecker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * The orchestration, written by hand. In Phase 1 it is sequential:
 *
 *   profile.txt ──Extractor──▶ profile.json ──┐
 *                                             ├─▶ Rules (code) ──▶ Matcher (LLM) ──▶ MatchResult
 *   adopter.json ─────────────────────────────┘
 *
 * Phase 2: the Matcher now goes through a critique loop with the Reviewer (see ReviewLoop).
 *
 * Stages talk through typed JSON files. It is the simplest possible "bus", and it lets a
 * human inspect or fix any step.
 */
@Component
public class MatchPipeline {

    private static final Logger log = LoggerFactory.getLogger(MatchPipeline.class);

    private final AnimalExtractorAgent extractor;
    private final MatcherAgent matcher;
    private final ReviewerAgent reviewer;
    private final ReviewLoop reviewLoop;
    private final HardConstraintChecker rules;
    private final JsonMapper json;
    private final Path dataDir;
    private final String modelName;

    public MatchPipeline(AnimalExtractorAgent extractor, MatcherAgent matcher, ReviewerAgent reviewer,
                         JsonMapper json, ChatModel chatModel, Messages messages,
                         @Value("${petadoption.data-dir}") Path dataDir,
                         @Value("${petadoption.review.max-revisions:2}") int maxRevisions) {
        this.extractor = extractor;
        this.matcher = matcher;
        this.reviewer = reviewer;
        this.rules = new HardConstraintChecker(messages);
        this.reviewLoop = new ReviewLoop(maxRevisions, messages);
        this.json = json;
        this.dataDir = dataDir;
        this.modelName = String.valueOf(chatModel.getDefaultOptions().getModel());
    }

    /** Stage 1: extracts the animal profiles that don't have a JSON profile yet (or all, with force). */
    public void extractAll(boolean force) throws IOException {
        Path rawDir = dataDir.resolve("animals/raw");
        Path outDir = dataDir.resolve("animals/profiles");
        Files.createDirectories(outDir);
        for (Path raw : list(rawDir, ".txt")) {
            String id = stripExtension(raw);
            Path out = outDir.resolve(id + ".json");
            if (Files.exists(out) && !force) {
                log.info("[{}] profile already exists, skipping (use --force to redo)", id);
                continue;
            }
            log.info("[{}] extracting...", id);
            AnimalProfile profile = extractor.extract(id, Files.readString(raw));
            json.writerWithDefaultPrettyPrinter().writeValue(out.toFile(), profile);
            log.info("[{}] saved to {}", id, out);
        }
    }

    /** Stage 2: for one adopter, assesses every animal and returns the ranking. */
    public List<MatchResult> matchAdopter(String adopterId) throws IOException {
        AdopterProfile adopter = json.readValue(
                dataDir.resolve("adopters/" + adopterId + ".json").toFile(), AdopterProfile.class);

        List<MatchResult> results = new ArrayList<>();
        for (Path file : list(dataDir.resolve("animals/profiles"), ".json")) {
            AnimalProfile animal = json.readValue(file.toFile(), AnimalProfile.class);
            results.add(matchPair(animal, adopter));
        }
        results.sort(Comparator.comparing(MatchResult::eligible).reversed()
                .thenComparing(Comparator.comparingInt(MatchResult::overallScore).reversed()));

        Path outDir = dataDir.resolve("results");
        Files.createDirectories(outDir);
        json.writerWithDefaultPrettyPrinter().writeValue(outDir.resolve(adopterId + ".json").toFile(), results);
        return results;
    }

    MatchResult matchPair(AnimalProfile animal, AdopterProfile adopter) {
        List<Dealbreaker> dealbreakers = rules.check(animal, adopter);
        List<String> questions = rules.openQuestions(animal, adopter);

        // Short circuit: if a rule rules the pair out, we do NOT call the LLM.
        // It saves cost and keeps persuasive text from "softening" a dealbreaker.
        if (!dealbreakers.isEmpty()) {
            log.info("[{}×{}] ruled out by rule: {}", animal.id(), adopter.id(),
                    dealbreakers.stream().map(Dealbreaker::rule).toList());
            return new MatchResult(animal.id(), adopter.id(), false, dealbreakers,
                    null, null, 0, questions, ReviewStatus.NOT_REVIEWED, List.of(), List.of(),
                    "rules-only", Instant.now());
        }

        log.info("[{}×{}] passed the rules, calling the Matcher...", animal.id(), adopter.id());
        String sheet = readSheet(animal.id());
        String adopterSource = readTranscript(adopter.id());

        // Here the orchestrator "stitches" the two agents together: each lambda closes over the
        // context (profiles and sources) that agent needs. ReviewLoop only sees assessments and reviews.
        ReviewLoop.Outcome outcome = reviewLoop.run(
                (previous, critique) -> previous == null
                        ? clampAll(matcher.assess(animal, adopter))
                        : clampAll(matcher.revise(animal, adopter, previous, critique)),
                assessment -> reviewer.review(sheet, adopterSource, animal, adopter, assessment));

        MatchAssessment finalAssessment = outcome.assessment();
        // Minimum, not average: the match has to be good in BOTH directions.
        int overall = Math.min(finalAssessment.adopterFitsAnimal().score(), finalAssessment.animalFitsAdopter().score());

        return new MatchResult(animal.id(), adopter.id(), true, List.of(),
                finalAssessment.adopterFitsAnimal(), finalAssessment.animalFitsAdopter(), overall, questions,
                outcome.status(), outcome.history(), outcome.flagsForHuman(), modelName, Instant.now());
    }

    private MatchAssessment clampAll(MatchAssessment assessment) {
        return new MatchAssessment(clamp(assessment.adopterFitsAnimal()), clamp(assessment.animalFitsAdopter()));
    }

    /** The transcript is optional: hand-written profiles (like Claire's) don't have one. */
    private String readTranscript(String adopterId) {
        Path transcript = dataDir.resolve("interviews/" + adopterId + ".txt");
        try {
            return Files.exists(transcript) ? Files.readString(transcript)
                    : "(no transcript: this profile was written by hand; treat it as the source)";
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private String readSheet(String animalId) {
        try {
            return Files.readString(dataDir.resolve("animals/raw/" + animalId + ".txt"));
        } catch (IOException exception) {
            throw new UncheckedIOException("Original animal profile text not found for " + animalId, exception);
        }
    }

    /** Output validation: the score is a contract (0-100); we don't trust the LLM to honor it. */
    private static DirectionalScore clamp(DirectionalScore directional) {
        int score = Math.max(0, Math.min(100, directional.score()));
        if (score != directional.score()) log.warn("score out of range ({}), clamped to {}", directional.score(), score);
        return new DirectionalScore(score, directional.justification(),
                directional.strengths() == null ? List.of() : directional.strengths(),
                directional.concerns() == null ? List.of() : directional.concerns());
    }

    private static List<Path> list(Path dir, String extension) throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(file -> file.toString().endsWith(extension)).sorted().toList();
        }
    }

    private static String stripExtension(Path file) {
        String fileName = file.getFileName().toString();
        return fileName.substring(0, fileName.lastIndexOf('.'));
    }
}
