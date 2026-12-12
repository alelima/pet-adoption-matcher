package org.petadoption.cli;

import org.petadoption.domain.Dealbreaker;
import org.petadoption.domain.MatchResult;
import org.petadoption.pipeline.MatchPipeline;
import org.petadoption.agent.InterviewerAgent;
import org.petadoption.agent.PersonaSimulatorAgent;
import org.petadoption.interview.InterviewSession;
import org.petadoption.interview.Respondent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Usage:
 *   extract [--force]    reads data/animals/raw/*.txt and writes data/animals/profiles/*.json
 *   match <adopterId>    writes the ranking to data/results/<adopterId>.json
 *   interview <adopterId> [--simulate <persona-file>]
 *                        interview (in the terminal, or simulated by an LLM) → data/adopters/<id>.json
 */
@Component
public class MatchCommand implements CommandLineRunner {

    private final MatchPipeline pipeline;
    private final InterviewSession interview;
    private final PersonaSimulatorAgent simulator;
    private final JsonMapper json;
    private final Path dataDir;

    public MatchCommand(MatchPipeline pipeline, InterviewSession interview, PersonaSimulatorAgent simulator,
                        JsonMapper json, @Value("${petadoption.data-dir}") Path dataDir) {
        this.pipeline = pipeline;
        this.interview = interview;
        this.simulator = simulator;
        this.json = json;
        this.dataDir = dataDir;
    }

    @Override
    public void run(String... args) throws Exception {
        if (args.length == 0) {
            System.out.println("Usage: extract [--force] | match <adopterId> | interview <adopterId> [--simulate <persona.txt>]");
            return;
        }
        switch (args[0]) {
            case "extract" -> pipeline.extractAll(Arrays.asList(args).contains("--force"));
            case "match" -> {
                if (args.length < 2) throw new IllegalArgumentException("Missing adopter id");
                print(args[1], pipeline.matchAdopter(args[1]));
            }
            case "interview" -> {
                if (args.length < 2) throw new IllegalArgumentException("Missing adopter id");
                runInterview(args[1], Arrays.asList(args));
            }
            default -> System.out.println("Unknown command: " + args[0]);
        }
    }

    private void runInterview(String id, List<String> args) throws Exception {
        int simulateIndex = args.indexOf("--simulate");
        boolean simulated = simulateIndex >= 0;
        var stdin = new BufferedReader(new InputStreamReader(System.in));

        Respondent respondent;
        if (simulated) {
            String persona = Files.readString(Path.of(args.get(simulateIndex + 1)));
            Respondent llm = simulator.respondentFor(persona);
            respondent = question -> {
                String answer = llm.answer(question);
                System.out.println("\n🐾 " + question + "\n🙂 " + answer);
                return answer;
            };
        } else {
            respondent = question -> {
                System.out.print("\n🐾 " + question + "\n> ");
                try { return stdin.readLine(); } catch (IOException exception) { return null; }
            };
        }

        InterviewSession.Outcome outcome = interview.run(id, respondent);

        System.out.println("\n=== Extracted profile ===\n" + json.writerWithDefaultPrettyPrinter().writeValueAsString(outcome.profile()));
        if (!outcome.missingTopics().isEmpty()) {
            System.out.println("⚠ Topics not covered (these fields may be wrong): " + outcome.missingTopics());
        }
        if (!outcome.evidenceProblems().isEmpty()) {
            System.out.println("⚠ Evidence problems (check these fields before saving):");
            outcome.evidenceProblems().forEach(problem -> System.out.println("   - " + problem));
        }
        if (!outcome.redactions().isEmpty()) {
            System.out.println("🔒 Personal data removed before reaching the model: " + outcome.redactions());
        }

        // Human in the loop: nothing is saved without confirmation. In a simulation the persona
        // is fictional and there is no human to confirm, so we save and warn.
        boolean save;
        if (simulated) {
            System.out.println("(simulation: saved without human confirmation; review the file)");
            save = true;
        } else {
            System.out.print("\nSave this profile? (y/n) ");
            save = "y".equalsIgnoreCase(String.valueOf(stdin.readLine()).trim());
        }
        if (!save) { System.out.println("Discarded."); return; }

        Files.createDirectories(dataDir.resolve("interviews"));
        json.writerWithDefaultPrettyPrinter().writeValue(dataDir.resolve("adopters/" + id + ".json").toFile(), outcome.profile());
        // The saved transcript is already the version filtered by the guardrail.
        Files.writeString(dataDir.resolve("interviews/" + id + ".txt"), InterviewerAgent.format(outcome.transcript()));
        System.out.println("Saved to data/adopters/" + id + ".json (transcript in data/interviews/" + id + ".txt)");
    }

    private static void print(String adopterId, List<MatchResult> results) {
        System.out.println("\n=== Ranking for " + adopterId + " (decision support: the shelter decides) ===\n");
        int position = 1;
        for (MatchResult result : results) {
            if (result.eligible()) {
                System.out.printf("%d. %-10s score %3d  (home→animal %d | animal→adopter %d)%n",
                        position++, result.animalId(), result.overallScore(),
                        result.adopterFitsAnimal().score(), result.animalFitsAdopter().score());
                System.out.println("   Home → animal:    " + result.adopterFitsAnimal().justification());
                System.out.println("   Animal → adopter: " + result.animalFitsAdopter().justification());
                result.adopterFitsAnimal().concerns().forEach(concern -> System.out.println("   ⚠ " + concern));
                System.out.println("   Review: " + result.reviewStatus() + " in " + result.reviewHistory().size() + " round(s)");
                result.reviewHistory().forEach(round -> round.issues().forEach(issue ->
                        System.out.printf("     r%d [%s/%s] %s%n", round.round(), issue.type(), issue.severity(), issue.detail())));
                result.flagsForHuman().forEach(flag -> System.out.println("   🚩 " + flag));
            } else {
                System.out.printf("✗ %-10s RULED OUT%n", result.animalId());
                for (Dealbreaker dealbreaker : result.dealbreakers()) {
                    System.out.printf("   %s: %s%n", dealbreaker.rule(), dealbreaker.detail());
                }
            }
            result.openQuestions().forEach(question -> System.out.println("   ? " + question));
            System.out.println();
        }
    }
}
