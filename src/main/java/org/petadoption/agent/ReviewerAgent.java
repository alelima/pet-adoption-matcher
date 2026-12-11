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
import java.util.List;

/**
 * Agente 4: (ficha, perfis, avaliação) → Review.
 *
 * Diferença importante em relação ao Matcher: o Revisor recebe as FONTES ORIGINAIS dos dois
 * lados (a ficha do animal e a transcrição da entrevista), não só os perfis extraídos. Ele é o
 * único agente que consegue comparar o trabalho dos outros com a fonte da verdade, e por isso
 * pode pegar erros dos dois extratores também.
 */
@Component
public class ReviewerAgent {

    private final ChatClient chat;
    private final String systemPrompt;
    private final JsonMapper json;

    public ReviewerAgent(ChatClient.Builder builder, JsonMapper json,
                         @Value("classpath:prompts/reviewer-system.st") Resource prompt,
                         @Value("${petadoption.output-language}") String language,
                         @Value("${petadoption.agents.reviewer.model:}") String model) throws IOException {
        this.chat = Agents.client(builder, model);
        this.json = json;
        this.systemPrompt = Agents.prompt(prompt, language);
    }

    /**
     * @param sheet          ficha original do animal (fonte da verdade do animal)
     * @param adopterSource  transcrição da entrevista (fonte da verdade do adotante), ou um aviso
     *                       de que o perfil foi escrito à mão
     */
    public Review review(String sheet, String adopterSource, AnimalProfile animal, AdopterProfile adopter,
                         MatchAssessment assessment) {
        var response = chat.prompt()
                .system(systemPrompt)
                .user(u -> u.text("""
                                FICHA ORIGINAL:
                                {sheet}

                                PERFIL DO ANIMAL:
                                {animal}

                                TRANSCRIÇÃO DA ENTREVISTA COM O ADOTANTE:
                                {transcript}

                                PERFIL DO ADOTANTE:
                                {adopter}

                                AVALIAÇÃO DO MATCHER:
                                {assessment}""")
                        .param("sheet", sheet)
                        .param("animal", json.writeValueAsString(animal))
                        .param("transcript", adopterSource)
                        .param("adopter", json.writeValueAsString(adopter.withEvidence(null)))
                        .param("assessment", json.writeValueAsString(assessment)))
                .advisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT)
                .call()
                .responseEntity(Review.class);

        AgentTelemetry.log("reviewer", animal.id() + "×" + adopter.id(), response.response());

        Review r = response.entity();
        if (r == null) throw new IllegalStateException("Revisor não devolveu uma revisão válida");
        return new Review(r.issues() == null ? List.of() : r.issues(),
                r.feedbackForMatcher() == null ? "" : r.feedbackForMatcher());
    }
}
