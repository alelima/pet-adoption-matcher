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
 * Agente 2: (AnimalProfile, AdopterProfile) → avaliação nos dois sentidos.
 *
 * O LLM NÃO devolve um MatchResult inteiro: só a parte que exige julgamento.
 * Elegibilidade, nota final, perguntas e metadados são montados em código pela pipeline.
 *
 * Fase 2: o Matcher também sabe REVISAR. Ele continua sem memória: a "conversa" com o
 * Revisor é reconstruída a cada chamada, passando explicitamente a avaliação anterior e a
 * crítica. O contexto é um dado que o orquestrador monta, não um histórico escondido.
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

    /** Primeira avaliação. */
    public MatchAssessment assess(AnimalProfile animal, AdopterProfile adopter) {
        return call(animal, adopter, "");
    }

    /** Nova avaliação, levando em conta a anterior e a crítica do Revisor. */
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
        // Mandamos os perfis SEM as evidências: o Matcher não precisa delas e economizamos tokens.
        String animalJson = json.writeValueAsString(withoutEvidence(animal));
        String adopterJson = json.writeValueAsString(adopter.withEvidence(null));

        var response = chat.prompt()
                .system(systemPrompt)
                .user(u -> u.text("Animal:\n{animal}\n\nAdotante:\n{adopter}{extra}")
                        .param("animal", animalJson)
                        .param("adopter", adopterJson)
                        .param("extra", extra))
                .advisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT)   // ver AnimalExtractorAgent
                .call()
                .responseEntity(MatchAssessment.class);

        AgentTelemetry.log(extra.isEmpty() ? "matcher" : "matcher-revise",
                animal.id() + "×" + adopter.id(), response.response());

        MatchAssessment a = response.entity();
        if (a == null || a.adopterFitsAnimal() == null || a.animalFitsAdopter() == null) {
            throw new IllegalStateException("Matcher devolveu avaliação incompleta para "
                    + animal.id() + "×" + adopter.id());
        }
        return a;
    }

    private static AnimalProfile withoutEvidence(AnimalProfile p) {
        return p.withEvidence(null);
    }
}
