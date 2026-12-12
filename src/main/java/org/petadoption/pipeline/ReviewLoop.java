package org.petadoption.pipeline;

import org.petadoption.i18n.Messages;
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
 * The critique loop: Matcher → Reviewer → (back to the Matcher?) → ...
 *
 * Three design decisions:
 * 1. The loop knows nothing about LLMs: it takes two functions. That makes it testable with no
 *    model and no cost (see ReviewLoopTest), same idea as the fake Ollama server, but in memory.
 * 2. The Reviewer observes; the CODE decides. Only HIGH issues the Matcher can fix send the work
 *    back. EXTRACTION_ERROR doesn't go back to the Matcher (it can't fix the extraction): it
 *    becomes a flag for a human. Routing by issue type.
 * 3. A hard cap on revisions. An agent loop without a cap is a cost without a cap, and two models
 *    can disagree forever. Out of rounds? The result is marked UNRESOLVED.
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
    private final Messages messages;

    public ReviewLoop(int maxRevisions, Messages messages) {
        this.maxRevisions = maxRevisions;
        this.messages = messages;
    }

    public Outcome run(Assessor matcher, Critic reviewer) {
        List<ReviewRound> history = new ArrayList<>();
        Set<String> flags = new LinkedHashSet<>();   // no duplicates across rounds

        MatchAssessment current = matcher.assess(null, null);
        for (int round = 1; ; round++) {
            Review review = reviewer.review(current);
            history.add(new ReviewRound(round, current.adopterFitsAnimal().score(),
                    current.animalFitsAdopter().score(), review.issues()));

            review.issues().stream()
                    .filter(issue -> issue.type() == IssueType.EXTRACTION_ERROR)
                    .forEach(issue -> flags.add(messages.get("flag.extractionError", issue.detail())));

            if (!needsRevision(review)) {
                var status = round == 1 ? ReviewStatus.APPROVED : ReviewStatus.APPROVED_AFTER_REVISION;
                return new Outcome(current, status, history, List.copyOf(flags));
            }
            if (round > maxRevisions) {
                log.warn("revision limit of {} reached; result marked UNRESOLVED", maxRevisions);
                flags.add(messages.get("flag.unresolved", maxRevisions));
                return new Outcome(current, ReviewStatus.UNRESOLVED, history, List.copyOf(flags));
            }
            log.info("round {}: Reviewer reported {} high-severity issue(s); sending back to the Matcher",
                    round, matcherFixable(review).size());
            current = matcher.assess(current, review);
        }
    }

    static boolean needsRevision(Review review) {
        return !matcherFixable(review).isEmpty();
    }

    private static List<ReviewIssue> matcherFixable(Review review) {
        return review.issues().stream()
                .filter(issue -> issue.severity() == Severity.HIGH && issue.type() != IssueType.EXTRACTION_ERROR)
                .toList();
    }
}
