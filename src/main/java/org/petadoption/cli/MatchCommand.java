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
            System.out.println("Uso: extract [--force] | match <adotanteId> | interview <adotanteId> [--simulate <persona.txt>]");
            return;
        }
        switch (args[0]) {
            case "extract" -> pipeline.extractAll(Arrays.asList(args).contains("--force"));
            case "match" -> {
                if (args.length < 2) throw new IllegalArgumentException("Informe o id do adotante");
                print(args[1], pipeline.matchAdopter(args[1]));
            }
            case "interview" -> {
                if (args.length < 2) throw new IllegalArgumentException("Informe o id do adotante");
                runInterview(args[1], Arrays.asList(args));
            }
            default -> System.out.println("Comando desconhecido: " + args[0]);
        }
    }

    private void runInterview(String id, List<String> args) throws Exception {
        int i = args.indexOf("--simulate");
        boolean simulated = i >= 0;
        var stdin = new BufferedReader(new InputStreamReader(System.in));

        Respondent respondent;
        if (simulated) {
            String persona = Files.readString(Path.of(args.get(i + 1)));
            Respondent llm = simulator.respondentFor(persona);
            respondent = q -> {
                String a = llm.answer(q);
                System.out.println("\n🐾 " + q + "\n🙂 " + a);
                return a;
            };
        } else {
            respondent = q -> {
                System.out.print("\n🐾 " + q + "\n> ");
                try { return stdin.readLine(); } catch (IOException e) { return null; }
            };
        }

        InterviewSession.Outcome out = interview.run(id, respondent);

        System.out.println("\n=== Perfil extraído ===\n" + json.writerWithDefaultPrettyPrinter().writeValueAsString(out.profile()));
        if (!out.missingTopics().isEmpty()) {
            System.out.println("⚠ Assuntos não cobertos (campos possivelmente errados): " + out.missingTopics());
        }
        if (!out.evidenceProblems().isEmpty()) {
            System.out.println("⚠ Problemas de evidência (confira estes campos antes de salvar):");
            out.evidenceProblems().forEach(pr -> System.out.println("   - " + pr));
        }
        if (!out.redactions().isEmpty()) {
            System.out.println("🔒 Dados pessoais removidos antes de chegar ao modelo: " + out.redactions());
        }

        // Human in the loop: nothing is saved without confirmation. In a simulation the persona
        // is fictional and there is no human to confirm, so we save and warn.
        boolean save;
        if (simulated) {
            System.out.println("(simulação: salvo sem confirmação humana; revise o arquivo)");
            save = true;
        } else {
            System.out.print("\nSalvar este perfil? (s/n) ");
            save = "s".equalsIgnoreCase(String.valueOf(stdin.readLine()).trim());
        }
        if (!save) { System.out.println("Descartado."); return; }

        Files.createDirectories(dataDir.resolve("interviews"));
        json.writerWithDefaultPrettyPrinter().writeValue(dataDir.resolve("adopters/" + id + ".json").toFile(), out.profile());
        // The saved transcript is already the version filtered by the guardrail.
        Files.writeString(dataDir.resolve("interviews/" + id + ".txt"), InterviewerAgent.format(out.transcript()));
        System.out.println("Salvo em data/adopters/" + id + ".json (transcrição em data/interviews/" + id + ".txt)");
    }

    private static void print(String adopterId, List<MatchResult> results) {
        System.out.println("\n=== Ranking para " + adopterId + " (apoio à decisão; quem decide é o abrigo) ===\n");
        int pos = 1;
        for (MatchResult r : results) {
            if (r.eligible()) {
                System.out.printf("%d. %-10s nota %3d  (lar→animal %d | animal→adotante %d)%n",
                        pos++, r.animalId(), r.overallScore(),
                        r.adopterFitsAnimal().score(), r.animalFitsAdopter().score());
                System.out.println("   Lar → animal:      " + r.adopterFitsAnimal().justification());
                System.out.println("   Animal → adotante: " + r.animalFitsAdopter().justification());
                r.adopterFitsAnimal().concerns().forEach(c -> System.out.println("   ⚠ " + c));
                System.out.println("   Revisão: " + r.reviewStatus() + " em " + r.reviewHistory().size() + " rodada(s)");
                r.reviewHistory().forEach(round -> round.issues().forEach(i ->
                        System.out.printf("     r%d [%s/%s] %s%n", round.round(), i.type(), i.severity(), i.detail())));
                r.flagsForHuman().forEach(f -> System.out.println("   🚩 " + f));
            } else {
                System.out.printf("✗ %-10s ELIMINADO%n", r.animalId());
                for (Dealbreaker d : r.dealbreakers()) {
                    System.out.printf("   %s: %s%n", d.rule(), d.detail());
                }
            }
            r.openQuestions().forEach(q -> System.out.println("   ? " + q));
            System.out.println();
        }
    }
}
