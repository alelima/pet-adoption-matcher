package org.petadoption.pipeline;

import org.petadoption.i18n.Messages;
import org.petadoption.domain.*;
import org.petadoption.domain.Enums.IssueType;
import org.petadoption.domain.Enums.ReviewStatus;
import org.petadoption.domain.Enums.Severity;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The ORCHESTRATION tested without an LLM: "scripted" agents return fixed answers.
 * We test the loop's behavior (how many rounds, routing, cap), not the model's quality.
 */
class ReviewLoopTest {

    private static MatchAssessment assessment(int score) {
        var directional = new DirectionalScore(score, "j", List.of(), List.of());
        return new MatchAssessment(directional, directional);
    }

    private static Review ok() {
        return new Review(List.of(), "");
    }

    private static Review issue(IssueType type, Severity severity) {
        return new Review(List.of(new ReviewIssue(type, severity, "detalhe")), "corrija");
    }

    /** Scripted Matcher: returns scores 60, 70, 80... and counts the calls. */
    private static class ScriptedMatcher implements ReviewLoop.Assessor {
        int calls = 0;
        Review lastCritique;
        @Override public MatchAssessment assess(MatchAssessment previous, Review critique) {
            lastCritique = critique;
            return assessment(60 + 10 * calls++);
        }
    }

    private static ReviewLoop.Critic scriptedReviewer(Review... reviews) {
        Deque<Review> queue = new ArrayDeque<>(List.of(reviews));
        return assessment -> queue.isEmpty() ? ok() : queue.poll();
    }

    @Test
    void approvedOnFirstTryCallsMatcherOnce() {
        var matcher = new ScriptedMatcher();
        var outcome = new ReviewLoop(2, Messages.forTag("en")).run(matcher, scriptedReviewer(ok()));
        assertThat(matcher.calls).isEqualTo(1);
        assertThat(outcome.status()).isEqualTo(ReviewStatus.APPROVED);
        assertThat(outcome.history()).hasSize(1);
    }

    @Test
    void highIssueSendsWorkBackWithTheCritique() {
        var matcher = new ScriptedMatcher();
        var critique = issue(IssueType.HALLUCINATION, Severity.HIGH);
        var outcome = new ReviewLoop(2, Messages.forTag("en")).run(matcher, scriptedReviewer(critique, ok()));
        assertThat(matcher.calls).isEqualTo(2);
        assertThat(matcher.lastCritique).isSameAs(critique);   // the context reached the Matcher
        assertThat(outcome.status()).isEqualTo(ReviewStatus.APPROVED_AFTER_REVISION);
        assertThat(outcome.assessment().adopterFitsAnimal().score()).isEqualTo(70);
    }

    @Test
    void lowIssuesDoNotTriggerRevision() {
        var matcher = new ScriptedMatcher();
        var outcome = new ReviewLoop(2, Messages.forTag("en")).run(matcher, scriptedReviewer(issue(IssueType.BIAS, Severity.LOW)));
        assertThat(matcher.calls).isEqualTo(1);
        assertThat(outcome.status()).isEqualTo(ReviewStatus.APPROVED);
    }

    @Test
    void extractionErrorGoesToHumanNotBackToMatcher() {
        var matcher = new ScriptedMatcher();
        var outcome = new ReviewLoop(2, Messages.forTag("en")).run(matcher,
                scriptedReviewer(issue(IssueType.EXTRACTION_ERROR, Severity.HIGH)));
        assertThat(matcher.calls).isEqualTo(1);
        assertThat(outcome.flagsForHuman()).singleElement().asString().contains("Possible extraction error");
    }

    @Test
    void endlessDisagreementStopsAtTheCeiling() {
        var matcher = new ScriptedMatcher();
        var high = issue(IssueType.SCORE_INCONSISTENT, Severity.HIGH);
        var outcome = new ReviewLoop(2, Messages.forTag("en")).run(matcher, assessment -> high);   // the Reviewer is never satisfied
        assertThat(matcher.calls).isEqualTo(3);                // 1 assessment + 2 revisions
        assertThat(outcome.status()).isEqualTo(ReviewStatus.UNRESOLVED);
        assertThat(outcome.history()).hasSize(3);
    }
}
