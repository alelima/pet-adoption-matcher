package org.petadoption.agent;

import org.petadoption.interview.Respondent;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * A TEST tool, not a product feature: an LLM that role-plays a fictional adopter from a
 * persona description. It lets us test the Interviewer without a human typing, with answers
 * that adapt to the order of the questions (which a fixed script couldn't do).
 *
 * This agent has memory: it keeps what it already answered, so the persona stays consistent.
 */
@Component
public class PersonaSimulatorAgent {

    private static final String SYSTEM = """
            Você interpreta uma pessoa FICTÍCIA que quer adotar um animal e está sendo entrevistada
            por um abrigo. Responda como essa pessoa, em primeira pessoa, em {language}, com 1 a 3
            frases, de forma natural. Responda só ao que foi perguntado, sem antecipar outros
            assuntos, exceto quando a descrição da persona disser o contrário.
            Use SOMENTE os fatos da descrição; se perguntarem algo que ela não cobre, diga que não
            sabe ou improvise algo neutro e coerente.

            Descrição da persona:
            {persona}""";

    private final ChatClient chat;
    private final String language;

    public PersonaSimulatorAgent(ChatClient.Builder builder,
                                 @Value("${petadoption.output-language}") String language,
                                 @Value("${petadoption.agents.persona.model:}") String model) {
        this.chat = Agents.client(builder, model);
        this.language = language;
    }

    public Respondent respondentFor(String persona) {
        String system = SYSTEM.replace("{language}", language).replace("{persona}", persona);
        List<String> history = new ArrayList<>();
        return question -> {
            String context = history.isEmpty() ? "" : "Suas respostas anteriores:\n" + String.join("\n", history) + "\n\n";
            var response = chat.prompt()
                    .system(system)
                    .user(user -> user.text("{context}Pergunta do entrevistador: {question}")
                            .param("context", context).param("question", question))
                    .call()
                    .chatResponse();
            AgentTelemetry.log("persona", "answer-" + history.size(), response);
            String answer = response.getResult().getOutput().getText().trim();
            history.add("- P: " + question + " R: " + answer);
            return answer;
        };
    }
}
