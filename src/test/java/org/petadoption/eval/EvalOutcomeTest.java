package org.petadoption.eval;

import org.junit.jupiter.api.Test;
import org.petadoption.eval.AnimalExtractionEval.Outcome;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** The eval's grading logic is plain code: it gets ordinary unit tests and runs in CI. */
class EvalOutcomeTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    private JsonNode json(String text) {
        return mapper.readTree(text);
    }

    @Test
    void sameValueIsOk() {
        assertThat(AnimalExtractionEval.compare(json("\"YES\""), json("\"YES\""))).isEqualTo(Outcome.OK);
        assertThat(AnimalExtractionEval.compare(json("{\"status\":\"LIMITED\",\"value\":5}"),
                json("{\"status\":\"LIMITED\",\"value\":5}"))).isEqualTo(Outcome.OK);
    }

    @Test
    void unknownInsteadOfAStatedValueIsMissed() {
        // Safe: UNKNOWN becomes a question for the shelter.
        assertThat(AnimalExtractionEval.compare(json("\"NO\""), json("\"UNKNOWN\""))).isEqualTo(Outcome.MISSED);
        assertThat(AnimalExtractionEval.compare(json("{\"status\":\"LIMITED\",\"value\":5}"),
                json("{\"status\":\"UNKNOWN\",\"value\":0}"))).isEqualTo(Outcome.MISSED);
    }

    @Test
    void aDifferentValueIsWrong() {
        assertThat(AnimalExtractionEval.compare(json("\"NO\""), json("\"YES\""))).isEqualTo(Outcome.WRONG);
        assertThat(AnimalExtractionEval.compare(json("{\"status\":\"LIMITED\",\"value\":5}"),
                json("{\"status\":\"LIMITED\",\"value\":8}"))).isEqualTo(Outcome.WRONG);
    }

    @Test
    void aValueInventedFromSilenceIsWrong() {
        // The profile says nothing; the model answered anyway. Not "missed": invented.
        assertThat(AnimalExtractionEval.compare(json("\"UNKNOWN\""), json("\"YES\""))).isEqualTo(Outcome.WRONG);
        assertThat(AnimalExtractionEval.compare(json("{\"status\":\"UNKNOWN\",\"months\":0}"),
                json("{\"status\":\"KNOWN\",\"months\":36}"))).isEqualTo(Outcome.WRONG);
    }
}
