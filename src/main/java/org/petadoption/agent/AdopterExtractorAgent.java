package org.petadoption.agent;

import org.petadoption.i18n.Messages;
import org.petadoption.domain.AdopterProfile;
import org.petadoption.interview.Exchange;
import org.springframework.ai.chat.client.AdvisorParams;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

/**
 * Interview transcript → AdopterProfile (with evidence).
 *
 * The adopter-side "sibling" of AnimalExtractorAgent. By default it uses the judgment model
 * (empty petadoption.agents.adopter-extractor.model = provider default, qwen3.8).
 */
@Component
public class AdopterExtractorAgent {

    private final ChatClient chat;
    private final String systemPrompt;

    public AdopterExtractorAgent(ChatClient.Builder builder,
                                 @Value("classpath:prompts/adopter-extractor-system.st") Resource prompt,
                                 Messages messages,
                                 @Value("${petadoption.agents.adopter-extractor.model:}") String model) throws IOException {
        this.chat = Agents.client(builder, model);
        this.systemPrompt = Agents.prompt(prompt, messages.languageName());
    }

    public AdopterProfile extract(List<Exchange> transcript) {
        var response = chat.prompt()
                .system(systemPrompt)
                .user(user -> user.text("Interview transcript:\n\n{transcript}").param("transcript", InterviewerAgent.format(transcript)))
                .advisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT)
                .call()
                .responseEntity(AdopterProfile.class);
        AgentTelemetry.log("adopter-extractor", "transcript", response.response());
        AdopterProfile profile = response.entity();
        if (profile == null) throw new IllegalStateException("Could not extract the adopter profile");
        return profile;
    }
}
