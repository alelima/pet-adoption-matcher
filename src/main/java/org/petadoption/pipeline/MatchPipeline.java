package org.petadoption.pipeline;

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
 * A orquestração, escrita à mão. Na Fase 1 ela é sequencial:
 *
 *   ficha.txt ──Extrator──▶ profile.json ──┐
 *                                          ├─▶ Regras (código) ──▶ Matcher (LLM) ──▶ MatchResult
 *   adotante.json ─────────────────────────┘
 *
 * Fase 2: o Matcher agora passa por um loop de crítica com o Revisor (ver ReviewLoop).
 *
 * Os estágios conversam por arquivos JSON tipados. É o "barramento" mais simples possível,
 * e deixa um humano inspecionar ou corrigir qualquer passo.
 */
@Component
public class MatchPipeline {

    private static final Logger log = LoggerFactory.getLogger(MatchPipeline.class);

    private final AnimalExtractorAgent extractor;
    private final MatcherAgent matcher;
    private final ReviewerAgent reviewer;
    private final ReviewLoop reviewLoop;
    private final HardConstraintChecker rules = new HardConstraintChecker();
    private final JsonMapper json;
    private final Path dataDir;
    private final String modelName;

    public MatchPipeline(AnimalExtractorAgent extractor, MatcherAgent matcher, ReviewerAgent reviewer,
                         JsonMapper json, ChatModel chatModel,
                         @Value("${petadoption.data-dir}") Path dataDir,
                         @Value("${petadoption.review.max-revisions:2}") int maxRevisions) {
        this.extractor = extractor;
        this.matcher = matcher;
        this.reviewer = reviewer;
        this.reviewLoop = new ReviewLoop(maxRevisions);
        this.json = json;
        this.dataDir = dataDir;
        this.modelName = String.valueOf(chatModel.getDefaultOptions().getModel());
    }

    /** Estágio 1: extrai as fichas que ainda não têm perfil (ou todas, com force). */
    public void extractAll(boolean force) throws IOException {
        Path rawDir = dataDir.resolve("animals/raw");
        Path outDir = dataDir.resolve("animals/profiles");
        Files.createDirectories(outDir);
        for (Path raw : list(rawDir, ".txt")) {
            String id = stripExt(raw);
            Path out = outDir.resolve(id + ".json");
            if (Files.exists(out) && !force) {
                log.info("[{}] perfil já existe, pulando (use --force para refazer)", id);
                continue;
            }
            log.info("[{}] extraindo...", id);
            AnimalProfile p = extractor.extract(id, Files.readString(raw));
            json.writerWithDefaultPrettyPrinter().writeValue(out.toFile(), p);
            log.info("[{}] salvo em {}", id, out);
        }
    }

    /** Estágio 2: para um adotante, avalia todos os animais e devolve o ranking. */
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

        // Curto-circuito: se uma regra elimina o par, NÃO chamamos o LLM.
        // Economiza custo e evita que um texto persuasivo "relativize" uma eliminatória.
        if (!dealbreakers.isEmpty()) {
            log.info("[{}×{}] eliminado por regra: {}", animal.id(), adopter.id(),
                    dealbreakers.stream().map(Dealbreaker::rule).toList());
            return new MatchResult(animal.id(), adopter.id(), false, dealbreakers,
                    null, null, 0, questions, ReviewStatus.NOT_REVIEWED, List.of(), List.of(),
                    "rules-only", Instant.now());
        }

        log.info("[{}×{}] passou nas regras, chamando o Matcher...", animal.id(), adopter.id());
        String sheet = readSheet(animal.id());
        String adopterSource = readTranscript(adopter.id());

        // Aqui o orquestrador "costura" os dois agentes: cada lambda fecha sobre o contexto
        // (perfis e ficha) que aquele agente precisa. O ReviewLoop só vê avaliações e revisões.
        ReviewLoop.Outcome outcome = reviewLoop.run(
                (previous, critique) -> previous == null
                        ? clampAll(matcher.assess(animal, adopter))
                        : clampAll(matcher.revise(animal, adopter, previous, critique)),
                assessment -> reviewer.review(sheet, adopterSource, animal, adopter, assessment));

        MatchAssessment a = outcome.assessment();
        // Mínimo, não média: o match precisa ser bom NOS DOIS sentidos.
        int overall = Math.min(a.adopterFitsAnimal().score(), a.animalFitsAdopter().score());

        return new MatchResult(animal.id(), adopter.id(), true, List.of(),
                a.adopterFitsAnimal(), a.animalFitsAdopter(), overall, questions,
                outcome.status(), outcome.history(), outcome.flagsForHuman(), modelName, Instant.now());
    }

    private MatchAssessment clampAll(MatchAssessment a) {
        return new MatchAssessment(clamp(a.adopterFitsAnimal()), clamp(a.animalFitsAdopter()));
    }

    /** A transcrição é opcional: perfis escritos à mão (como a Claire) não têm uma. */
    private String readTranscript(String adopterId) {
        Path t = dataDir.resolve("interviews/" + adopterId + ".txt");
        try {
            return Files.exists(t) ? Files.readString(t)
                    : "(não há transcrição: este perfil foi escrito à mão; trate-o como fonte)";
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String readSheet(String animalId) {
        try {
            return Files.readString(dataDir.resolve("animals/raw/" + animalId + ".txt"));
        } catch (IOException e) {
            throw new UncheckedIOException("Ficha original não encontrada para " + animalId, e);
        }
    }

    /** Validação de saída: a nota é um contrato (0-100); não confiamos que o LLM o respeite. */
    private static DirectionalScore clamp(DirectionalScore s) {
        int score = Math.max(0, Math.min(100, s.score()));
        if (score != s.score()) log.warn("nota fora da faixa ({}), ajustada para {}", s.score(), score);
        return new DirectionalScore(score, s.justification(),
                s.strengths() == null ? List.of() : s.strengths(),
                s.concerns() == null ? List.of() : s.concerns());
    }

    private static List<Path> list(Path dir, String ext) throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(p -> p.toString().endsWith(ext)).sorted().toList();
        }
    }

    private static String stripExt(Path p) {
        String n = p.getFileName().toString();
        return n.substring(0, n.lastIndexOf('.'));
    }
}
