package org.petadoption.agent;

import org.petadoption.i18n.Messages;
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
            You play a FICTIONAL person who wants to adopt an animal and is being interviewed by a
            shelter. Answer as that person, in the first person, in {language}, in 1 to 3
            sentences, naturally. Answer only what was asked, without bringing up other topics,
            unless the persona description says otherwise.
            Use ONLY the facts in the description; if asked something it doesn't cover, say you
            don't know or improvise something neutral and consistent.

            Persona description:
            {persona}""";

    private final ChatClient chat;
    private final String language;

    public PersonaSimulatorAgent(ChatClient.Builder builder,
                                 Messages messages,
                                 @Value("${petadoption.agents.persona.model:}") String model) {
        this.chat = Agents.client(builder, model);
        this.language = messages.languageName();
    }

    public Respondent respondentFor(String persona) {
        String system = SYSTEM.replace("{language}", language).replace("{persona}", persona);
        List<String> history = new ArrayList<>();
        return question -> {
            String context = history.isEmpty() ? "" : "Your previous answers:\n" + String.join("\n", history) + "\n\n";
            var response = chat.prompt()
                    .system(system)
                    .user(user -> user.text("{context}Interviewer's question: {question}")
                            .param("context", context).param("question", question))
                    .call()
                    .chatResponse();
            AgentTelemetry.log("persona", "answer-" + history.size(), response);
            String answer = response.getResult().getOutput().getText().trim();
            history.add("- Q: " + question + " A: " + answer);
            return answer;
        };
    }
}
