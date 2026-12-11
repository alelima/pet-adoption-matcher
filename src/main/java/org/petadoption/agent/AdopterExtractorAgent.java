package org.petadoption.agent;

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
 * Transcrição da entrevista → AdopterProfile (com evidências).
 *
 * É o "irmão" do AnimalExtractorAgent do lado do adotante, e usa por padrão o modelo de
 * julgamento (petadoption.agents.adopter-extractor.model vazio = modelo padrão, qwen3.8).
 */
@Component
public class AdopterExtractorAgent {

    private final ChatClient chat;
    private final String systemPrompt;

    public AdopterExtractorAgent(ChatClient.Builder builder,
                                 @Value("classpath:prompts/adopter-extractor-system.st") Resource prompt,
                                 @Value("${petadoption.output-language}") String language,
                                 @Value("${petadoption.agents.adopter-extractor.model:}") String model) throws IOException {
        this.chat = Agents.client(builder, model);
        this.systemPrompt = Agents.prompt(prompt, language);
    }

    public AdopterProfile extract(List<Exchange> transcript) {
        var response = chat.prompt()
                .system(systemPrompt)
                .user(u -> u.text("Transcrição da entrevista:\n\n{t}").param("t", InterviewerAgent.format(transcript)))
                .advisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT)
                .call()
                .responseEntity(AdopterProfile.class);
        AgentTelemetry.log("adopter-extractor", "transcript", response.response());
        AdopterProfile p = response.entity();
        if (p == null) throw new IllegalStateException("Não foi possível extrair o perfil do adotante");
        return p;
    }
}
