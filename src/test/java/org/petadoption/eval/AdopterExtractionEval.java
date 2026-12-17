package org.petadoption.eval;

import org.petadoption.agent.AdopterExtractorAgent;
import org.petadoption.agent.AgentRole;
import org.petadoption.agent.InterviewerAgent;
import org.petadoption.domain.AdopterProfile;
import org.petadoption.domain.CurrentPet;
import org.petadoption.guardrail.EvidenceCoherence;
import org.petadoption.guardrail.EvidenceVerifier;
import org.petadoption.guardrail.PiiRedactor;
import org.petadoption.interview.Exchange;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Interview transcript → AdopterProfile. Cases: src/test/resources/eval/adopters/<id>.json, with
 * the transcript next to it in <id>.txt. Transcripts are fictional and written by hand, in the
 * format the interview produces: "Interviewer: ..." / "Adopter: ..." blocks.
 *
 * Follows the real path of InterviewSession: answers go through the personal-data filter, the
 * extractor reads the transcript, and quotes are checked against it.
 */
@SpringBootTest
class AdopterExtractionEval extends ExtractionEval<AdopterProfile> {

    @Autowired AdopterExtractorAgent extractor;

    private final PiiRedactor redactor = new PiiRedactor();
    private final EvidenceVerifier verifier = new EvidenceVerifier();

    @Override
    protected String name() {
        return "adopter";
    }

    @Override
    protected AgentRole role() {
        return AgentRole.ADOPTER_EXTRACTOR;
    }

    @Override
    protected Path casesDirectory() {
        return Path.of("src/test/resources/eval/adopters");
    }

    @Override
    protected Class<AdopterProfile> profileType() {
        return AdopterProfile.class;
    }

    @Override
    protected Extraction<AdopterProfile> extract(String caseId) throws IOException {
        List<Exchange> transcript = readTranscript(casesDirectory().resolve(caseId + ".txt")).stream()
                .map(exchange -> new Exchange(exchange.question(), redactor.redact(exchange.answer()).text()))
                .toList();
        AdopterProfile profile = extractor.extract(transcript);
        var verification = verifier.verify(profile.evidence(), InterviewerAgent.format(transcript));
        return new Extraction<>(profile, verification.valid(),
                Stream.concat(verification.problems().stream(),
                        EvidenceCoherence.check(profile.withEvidence(verification.valid()), verification.valid())
                                .stream()).toList());
    }

    /**
     * Graded in the form the decision uses. Order means nothing in these lists. For current pets,
     * the rules only ask WHICH species live in the home (HardConstraintChecker), so "two cats"
     * as one entry or two is the same answer: the species are graded as a set.
     */
    @Override
    protected JsonNode graded(AdopterProfile profile) {
        ObjectNode node = (ObjectNode) mapper.valueToTree(profile);
        node.set("kidsAges", mapper.valueToTree(nullSafe(profile.kidsAges()).stream().sorted().toList()));
        node.set("currentPets", mapper.valueToTree(nullSafe(profile.currentPets()).stream()
                .map(CurrentPet::species).filter(Objects::nonNull).map(Enum::name).distinct().sorted().toList()));
        node.set("wantedSpecies", mapper.valueToTree(nullSafe(profile.wantedSpecies()).stream()
                .filter(Objects::nonNull).map(Enum::name).sorted().toList()));
        return node;
    }

    private static <T> List<T> nullSafe(List<T> list) {
        return list == null ? List.of() : list;
    }

    /** Parses the transcript format InterviewerAgent.format writes. */
    static List<Exchange> readTranscript(Path file) throws IOException {
        List<Exchange> exchanges = new ArrayList<>();
        for (String block : Files.readString(file).strip().split("\\n\\s*\\n")) {
            String[] lines = block.strip().split("\\n", 2);
            assertThat(lines).as("block in %s: %s", file, block).hasSize(2);
            assertThat(lines[0]).as("question line in %s", file).startsWith("Interviewer: ");
            assertThat(lines[1]).as("answer line in %s", file).startsWith("Adopter: ");
            exchanges.add(new Exchange(lines[0].substring("Interviewer: ".length()).strip(),
                    lines[1].substring("Adopter: ".length()).strip()));
        }
        return exchanges;
    }
}
