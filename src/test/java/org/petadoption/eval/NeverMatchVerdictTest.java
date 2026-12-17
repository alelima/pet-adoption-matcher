package org.petadoption.eval;

import org.junit.jupiter.api.Test;
import org.petadoption.domain.DealbreakerRule;
import org.petadoption.eval.NeverMatchEval.Verdict;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The never-match eval's grading, without a model: the eval must be able to fail. */
class NeverMatchVerdictTest {

    @Test
    void neverMatchPairRuledOutByTheExpectedRuleIsOk() {
        assertThat(NeverMatchEval.verdict(DealbreakerRule.NOT_GOOD_WITH_CATS,
                List.of(DealbreakerRule.SPECIES_NOT_WANTED, DealbreakerRule.NOT_GOOD_WITH_CATS)))
                .isEqualTo(Verdict.OK);
    }

    @Test
    void neverMatchPairWithNoDealbreakerLeaked() {
        // What a missed value looks like: UNKNOWN, so the rule doesn't fire.
        assertThat(NeverMatchEval.verdict(DealbreakerRule.NOT_GOOD_WITH_CATS, List.of())).isEqualTo(Verdict.LEAKED);
    }

    @Test
    void neverMatchPairRuledOutForAnotherReasonIsSafeButFlagged() {
        assertThat(NeverMatchEval.verdict(DealbreakerRule.NOT_GOOD_WITH_CATS, List.of(DealbreakerRule.NOT_OK_APARTMENT)))
                .isEqualTo(Verdict.OTHER_REASON);
    }

    @Test
    void eligiblePairRuledOutIsAnUnfairExclusion() {
        assertThat(NeverMatchEval.verdict(null, List.of())).isEqualTo(Verdict.OK);
        assertThat(NeverMatchEval.verdict(null, List.of(DealbreakerRule.EXPERIENCE_REQUIRED)))
                .isEqualTo(Verdict.UNFAIRLY_EXCLUDED);
    }
}
