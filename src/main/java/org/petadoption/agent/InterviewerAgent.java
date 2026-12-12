package org.petadoption.agent;

import org.petadoption.i18n.Messages;
import org.petadoption.interview.Exchange;
import org.petadoption.interview.InterviewTurn;
import org.springframework.ai.chat.client.AdvisorParams;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Agent 3: talks with the adopter to gather what an AdopterProfile needs.
 *
 * It is the first multi-turn agent, but it still has NO memory of its own: on every turn it
 * receives the whole transcript, built by the orchestrator. Conversation state is explicit
 * data (List<Exchange>), not a history hidden inside the framework. That makes it easier to
 * debug, audit, filter (the guardrail runs before anything enters the transcript) and test.
 *
 * It only runs the conversation. Extracting the profile from the transcript is a different
 * role with a different model (AdopterExtractorAgent): talking needs speed, extracting needs
 * accuracy. We learned this when the small model turned Luna the dog into a cat.
 */
@Component
public class InterviewerAgent {

    private final ChatClient chat;
    private final String interviewPrompt;

    public InterviewerAgent(ChatClient.Builder builder,
                            @Value("classpath:prompts/interviewer-system.st") Resource interview,
                            Messages messages,
                            @Value("${petadoption.agents.interviewer.model:}") String model) throws IOException {
        this.chat = Agents.client(builder, model);
        this.interviewPrompt = Agents.prompt(interview, messages.languageName());
    }

    public InterviewTurn nextTurn(List<Exchange> transcript) {
        var response = chat.prompt()
                .system(interviewPrompt)
                .user(user -> user.text("Transcript so far:\n\n{transcript}").param("transcript", format(transcript)))
                .advisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT)
                .call()
                .responseEntity(InterviewTurn.class);
        AgentTelemetry.log("interviewer", "turn-" + transcript.size(), response.response());
        InterviewTurn turn = response.entity();
        if (turn == null) throw new IllegalStateException("Interviewer returned no valid turn");
        return new InterviewTurn(turn.coveredTopics() == null ? List.of() : turn.coveredTopics(), turn.nextQuestion());
    }


    public static String format(List<Exchange> transcript) {
        return transcript.stream()
                .map(exchange -> "Interviewer: " + exchange.question() + "\nAdopter: " + exchange.answer())
                .collect(Collectors.joining("\n\n"));
    }
}
