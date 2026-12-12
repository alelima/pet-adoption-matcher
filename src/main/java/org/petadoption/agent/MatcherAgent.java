package org.petadoption.agent;

import org.petadoption.domain.AdopterProfile;
import org.petadoption.domain.AnimalProfile;
import org.petadoption.domain.MatchAssessment;
import org.petadoption.domain.Review;
import org.springframework.ai.chat.client.AdvisorParams;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

/**
 * Agent 2: (AnimalProfile, AdopterProfile) → two-way assessment.
 *
 * The LLM does NOT return a whole MatchResult: only the part that needs judgment.
 * Eligibility, final score, questions and metadata are assembled in code by the pipeline.
 *
 * Phase 2: the Matcher can also REVISE. It is still stateless: the "conversation" with the
 * Reviewer is rebuilt on every call by explicitly passing the previous assessment and the
 * critique. Context is data the orchestrator assembles, not a hidden history.
 */
@Component
public class MatcherAgent {

    private final ChatClient chat;
    private final String systemPrompt;
    private final JsonMapper json;

    public MatcherAgent(ChatClient.Builder builder, JsonMapper json,
                        @Value("classpath:prompts/matcher-system.st") Resource prompt,
                        @Value("${petadoption.output-language}") String language,
                        @Value("${petadoption.agents.matcher.model:}") String model) throws IOException {
        this.chat = Agents.client(builder, model);
        this.json = json;
        this.systemPrompt = Agents.prompt(prompt, language);
    }

    /** First assessment. */
    public MatchAssessment assess(AnimalProfile animal, AdopterProfile adopter) {
        return call(animal, adopter, "");
    }

    /** New assessment, taking the previous one and the Reviewer's critique into account. */
    public MatchAssessment revise(AnimalProfile animal, AdopterProfile adopter,
                                  MatchAssessment previous, Review critique) {
        String extra = """


                SUA AVALIAÇÃO ANTERIOR:
                %s

                O REVISOR APONTOU ESTES PROBLEMAS:
                %s

                INSTRUÇÕES DO REVISOR:
                %s

                Produza uma nova avaliação completa corrigindo esses problemas. Mantenha o que
                estava correto. Se discordar de um ponto do Revisor, mantenha sua posição e explique
                na justificativa por quê.""".formatted(
                json.writeValueAsString(previous),
                json.writeValueAsString(critique.issues()),
                critique.feedbackForMatcher());
        return call(animal, adopter, extra);
    }

    private MatchAssessment call(AnimalProfile animal, AdopterProfile adopter, String extra) {
        // Profiles are sent WITHOUT evidence: the Matcher doesn't need it, and it saves tokens.
        String animalJson = json.writeValueAsString(withoutEvidence(animal));
        String adopterJson = json.writeValueAsString(adopter.withEvidence(null));

        var response = chat.prompt()
                .system(systemPrompt)
                .user(user -> user.text("Animal:\n{animal}\n\nAdotante:\n{adopter}{extra}")
                        .param("animal", animalJson)
                        .param("adopter", adopterJson)
                        .param("extra", extra))
                .advisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT)   // see AnimalExtractorAgent
                .call()
                .responseEntity(MatchAssessment.class);

        AgentTelemetry.log(extra.isEmpty() ? "matcher" : "matcher-revise",
                animal.id() + "×" + adopter.id(), response.response());

        MatchAssessment assessment = response.entity();
        if (assessment == null || assessment.adopterFitsAnimal() == null || assessment.animalFitsAdopter() == null) {
            throw new IllegalStateException("Matcher returned an incomplete assessment for "
                    + animal.id() + "×" + adopter.id());
        }
        return assessment;
    }

    private static AnimalProfile withoutEvidence(AnimalProfile animal) {
        return animal.withEvidence(null);
    }
}
