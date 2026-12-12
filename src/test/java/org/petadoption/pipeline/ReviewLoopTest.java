package org.petadoption.pipeline;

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
        var d = new DirectionalScore(score, "j", List.of(), List.of());
        return new MatchAssessment(d, d);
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
        return a -> queue.isEmpty() ? ok() : queue.poll();
    }

    @Test
    void approvedOnFirstTryCallsMatcherOnce() {
        var matcher = new ScriptedMatcher();
        var out = new ReviewLoop(2).run(matcher, scriptedReviewer(ok()));
        assertThat(matcher.calls).isEqualTo(1);
        assertThat(out.status()).isEqualTo(ReviewStatus.APPROVED);
        assertThat(out.history()).hasSize(1);
    }

    @Test
    void highIssueSendsWorkBackWithTheCritique() {
        var matcher = new ScriptedMatcher();
        var critique = issue(IssueType.HALLUCINATION, Severity.HIGH);
        var out = new ReviewLoop(2).run(matcher, scriptedReviewer(critique, ok()));
        assertThat(matcher.calls).isEqualTo(2);
        assertThat(matcher.lastCritique).isSameAs(critique);   // the context reached the Matcher
        assertThat(out.status()).isEqualTo(ReviewStatus.APPROVED_AFTER_REVISION);
        assertThat(out.assessment().adopterFitsAnimal().score()).isEqualTo(70);
    }

    @Test
    void lowIssuesDoNotTriggerRevision() {
        var matcher = new ScriptedMatcher();
        var out = new ReviewLoop(2).run(matcher, scriptedReviewer(issue(IssueType.BIAS, Severity.LOW)));
        assertThat(matcher.calls).isEqualTo(1);
        assertThat(out.status()).isEqualTo(ReviewStatus.APPROVED);
    }

    @Test
    void extractionErrorGoesToHumanNotBackToMatcher() {
        var matcher = new ScriptedMatcher();
        var out = new ReviewLoop(2).run(matcher,
                scriptedReviewer(issue(IssueType.EXTRACTION_ERROR, Severity.HIGH)));
        assertThat(matcher.calls).isEqualTo(1);
        assertThat(out.flagsForHuman()).singleElement().asString().contains("erro de extração");
    }

    @Test
    void endlessDisagreementStopsAtTheCeiling() {
        var matcher = new ScriptedMatcher();
        var high = issue(IssueType.SCORE_INCONSISTENT, Severity.HIGH);
        var out = new ReviewLoop(2).run(matcher, a -> high);   // the Reviewer is never satisfied
        assertThat(matcher.calls).isEqualTo(3);                // 1 assessment + 2 revisions
        assertThat(out.status()).isEqualTo(ReviewStatus.UNRESOLVED);
        assertThat(out.history()).hasSize(3);
    }
}
