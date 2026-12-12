package org.petadoption.agent;

import org.petadoption.i18n.Messages;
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
 * Agent 4: (sources, profiles, assessment) → Review.
 *
 * Key difference from the Matcher: the Reviewer receives the ORIGINAL SOURCES of both sides
 * (the animal profile text and the interview transcript), not just the extracted profiles.
 * It is the only agent that can check the others' work against the source of truth, so it
 * can also catch mistakes made by both extractors.
 */
@Component
public class ReviewerAgent {

    private final ChatClient chat;
    private final String systemPrompt;
    private final JsonMapper json;

    public ReviewerAgent(ChatClient.Builder builder, JsonMapper json,
                         @Value("classpath:prompts/reviewer-system.st") Resource prompt,
                         Messages messages,
                         @Value("${petadoption.agents.reviewer.model:}") String model) throws IOException {
        this.chat = Agents.client(builder, model);
        this.json = json;
        this.systemPrompt = Agents.prompt(prompt, messages.languageName());
    }

    /**
     * @param sheet          original animal profile text (source of truth for the animal)
     * @param adopterSource  interview transcript (source of truth for the adopter), or a note
     *                       saying the profile was written by hand
     */
    public Review review(String sheet, String adopterSource, AnimalProfile animal, AdopterProfile adopter,
                         MatchAssessment assessment) {
        var response = chat.prompt()
                .system(systemPrompt)
                .user(user -> user.text("""
                                ORIGINAL PROFILE TEXT:
                                {sheet}

                                ANIMAL PROFILE:
                                {animal}

                                INTERVIEW TRANSCRIPT WITH THE ADOPTER:
                                {transcript}

                                ADOPTER PROFILE:
                                {adopter}

                                MATCHER ASSESSMENT:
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

        Review review = response.entity();
        if (review == null) throw new IllegalStateException("Reviewer returned no valid review");
        return new Review(review.issues() == null ? List.of() : review.issues(),
                review.feedbackForMatcher() == null ? "" : review.feedbackForMatcher());
    }
}
