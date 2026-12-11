package org.petadoption.agent;

import org.petadoption.interview.Respondent;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Ferramenta de TESTE, não de produto: um LLM que interpreta um adotante fictício a partir de
 * uma descrição de persona. Permite testar o Entrevistador sem um humano digitando, e com
 * respostas que se adaptam à ordem das perguntas (o que um roteiro fixo não faria).
 *
 * Este agente tem memória: guarda o que já respondeu, para manter a persona coerente.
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
                    .user(u -> u.text("{context}Pergunta do entrevistador: {q}")
                            .param("context", context).param("q", question))
                    .call()
                    .chatResponse();
            AgentTelemetry.log("persona", "answer-" + history.size(), response);
            String answer = response.getResult().getOutput().getText().trim();
            history.add("- P: " + question + " R: " + answer);
            return answer;
        };
    }
}
