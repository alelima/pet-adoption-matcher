package org.petadoption.pipeline;

import org.petadoption.domain.MatchAssessment;
import org.petadoption.domain.Review;
import org.petadoption.domain.ReviewIssue;
import org.petadoption.domain.ReviewRound;
import org.petadoption.domain.Enums.IssueType;
import org.petadoption.domain.Enums.ReviewStatus;
import org.petadoption.domain.Enums.Severity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * O loop de crítica: Matcher → Revisor → (volta ao Matcher?) → ...
 *
 * Três decisões de design:
 * 1. O loop não conhece LLMs: recebe duas funções. Por isso é testável sem modelo e sem custo
 *    (ver ReviewLoopTest), o mesmo raciocínio do servidor Ollama falso, só que em memória.
 * 2. O Revisor observa; o CÓDIGO decide. Só problemas HIGH que o Matcher consegue corrigir
 *    devolvem o trabalho. EXTRACTION_ERROR não volta ao Matcher (ele não pode consertar a
 *    extração): vira alerta para o humano. Roteamento por tipo de problema.
 * 3. Limite duro de revisões. Um loop de agentes sem teto é um custo sem teto, e dois modelos
 *    podem discordar para sempre. Esgotou? O resultado sai marcado como UNRESOLVED.
 */
public class ReviewLoop {

    private static final Logger log = LoggerFactory.getLogger(ReviewLoop.class);

    @FunctionalInterface
    public interface Assessor { MatchAssessment assess(MatchAssessment previous, Review critique); }

    @FunctionalInterface
    public interface Critic { Review review(MatchAssessment assessment); }

    public record Outcome(MatchAssessment assessment, ReviewStatus status,
                          List<ReviewRound> history, List<String> flagsForHuman) {}

    private final int maxRevisions;

    public ReviewLoop(int maxRevisions) {
        this.maxRevisions = maxRevisions;
    }

    public Outcome run(Assessor matcher, Critic reviewer) {
        List<ReviewRound> history = new ArrayList<>();
        Set<String> flags = new LinkedHashSet<>();   // sem duplicatas entre rodadas

        MatchAssessment current = matcher.assess(null, null);
        for (int round = 1; ; round++) {
            Review review = reviewer.review(current);
            history.add(new ReviewRound(round, current.adopterFitsAnimal().score(),
                    current.animalFitsAdopter().score(), review.issues()));

            review.issues().stream()
                    .filter(i -> i.type() == IssueType.EXTRACTION_ERROR)
                    .forEach(i -> flags.add("Possível erro de extração: " + i.detail()));

            if (!needsRevision(review)) {
                var status = round == 1 ? ReviewStatus.APPROVED : ReviewStatus.APPROVED_AFTER_REVISION;
                return new Outcome(current, status, history, List.copyOf(flags));
            }
            if (round > maxRevisions) {
                log.warn("limite de {} revisões atingido; resultado marcado como UNRESOLVED", maxRevisions);
                flags.add("O Revisor ainda aponta problemas graves após " + maxRevisions + " revisões.");
                return new Outcome(current, ReviewStatus.UNRESOLVED, history, List.copyOf(flags));
            }
            log.info("rodada {}: Revisor apontou {} problema(s) grave(s); devolvendo ao Matcher",
                    round, matcherFixable(review).size());
            current = matcher.assess(current, review);
        }
    }

    static boolean needsRevision(Review review) {
        return !matcherFixable(review).isEmpty();
    }

    private static List<ReviewIssue> matcherFixable(Review review) {
        return review.issues().stream()
                .filter(i -> i.severity() == Severity.HIGH && i.type() != IssueType.EXTRACTION_ERROR)
                .toList();
    }
}
