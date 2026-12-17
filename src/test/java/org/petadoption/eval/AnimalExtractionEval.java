package org.petadoption.eval;

import org.petadoption.agent.AgentRole;
import org.petadoption.agent.AnimalExtractorAgent;
import org.petadoption.domain.AnimalProfile;
import org.petadoption.guardrail.EvidenceCoherence;
import org.petadoption.guardrail.ProfileConsistency;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * Animal profile text → AnimalProfile. Cases: src/test/resources/eval/animals/<id>.json; the
 * profile texts are the ones the CLI uses, in data/animals/raw/<id>.txt.
 */
@SpringBootTest
class AnimalExtractionEval extends ExtractionEval<AnimalProfile> {

    private static final Path SHEETS = Path.of("data/animals/raw");

    @Autowired AnimalExtractorAgent extractor;

    @Override
    protected String name() {
        return "animal";
    }

    @Override
    protected AgentRole role() {
        return AgentRole.EXTRACTOR;
    }

    @Override
    protected Path casesDirectory() {
        return Path.of("src/test/resources/eval/animals");
    }

    @Override
    protected Class<AnimalProfile> profileType() {
        return AnimalProfile.class;
    }

    @Override
    protected Extraction<AnimalProfile> extract(String caseId) throws IOException {
        // The agent already keeps only the quotes found in the profile text.
        AnimalProfile profile = extractor.extract(caseId, Files.readString(SHEETS.resolve(caseId + ".txt")));
        return new Extraction<>(profile, profile.evidence(),
                Stream.concat(EvidenceCoherence.check(profile, profile.evidence()).stream(),
                        ProfileConsistency.check(profile).stream()).toList());
    }
}
