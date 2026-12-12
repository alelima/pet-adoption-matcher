package org.petadoption.agent;

import org.petadoption.domain.Age;
import org.petadoption.domain.AnimalProfile;
import org.petadoption.guardrail.EvidenceCoherence;
import org.petadoption.rules.AgeClassifier;
import org.petadoption.guardrail.EvidenceVerifier;
import org.petadoption.domain.Limit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.AdvisorParams;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Agent 1: free-text animal profile → AnimalProfile.
 *
 * Contract: input = profile text; output = validated AnimalProfile.
 * The agent knows nothing about the Matcher: it only knows its own contract.
 */
@Component
public class AnimalExtractorAgent {

    private static final Logger log = LoggerFactory.getLogger(AnimalExtractorAgent.class);

    private final ChatClient chat;
    private final String systemPrompt;
    private final EvidenceVerifier verifier = new EvidenceVerifier();

    public AnimalExtractorAgent(ChatClient.Builder builder,
                                @Value("classpath:prompts/extractor-system.st") Resource prompt,
                                @Value("${petadoption.output-language}") String language) throws IOException {
        this.chat = builder.build();
        this.systemPrompt = prompt.getContentAsString(StandardCharsets.UTF_8).replace("{language}", language);
    }

    public AnimalProfile extract(String id, String sheet) {
        var response = chat.prompt()
                .system(systemPrompt)
                .user(u -> u.text("Ficha do animal:\n\n{sheet}").param("sheet", sheet))
                // NATIVE structured output: the schema is sent as an API parameter (Ollama's
                // "format" field) and the provider constrains generation to it. Without the flag,
                // the schema would just be text at the end of the message asking "please answer
                // in this format".
                .advisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT)
                .call()
                .responseEntity(AnimalProfile.class);

        AgentTelemetry.log("extractor", id, response.response());

        AnimalProfile profile = response.entity();
        if (profile == null) {
            throw new IllegalStateException("Extrator não devolveu um perfil válido para " + id);
        }
        return verifyEvidence(classifyAge(normalizeLimits(profile.withId(id))), sheet);
    }

    /**
     * Consistency check for limits. Native output guarantees the FORMAT (status is one of
     * the three values, value is an integer), but not the COHERENCE between the two fields.
     */
    private AnimalProfile normalizeLimits(AnimalProfile p) {
        Limit minKids = normalize(p.id(), "minKidsAge", p.minKidsAge(), 0, 17);
        Limit maxAlone = normalize(p.id(), "maxHoursAlone", p.maxHoursAlone(), 1, 24);
        return p.withLimits(minKids, maxAlone);
    }

    private static Limit normalize(String id, String field, Limit l, int min, int max) {
        if (l == null || l.status() == null) return Limit.UNKNOWN;
        if (!l.isLimited()) return new Limit(l.status(), 0);   // value is meaningless here
        if (l.value() < min || l.value() > max) {
            // LIMITED with an absurd value (e.g. 0h alone) is more likely invented than stated:
            // downgrade to UNKNOWN, which becomes a question for the shelter, and warn.
            log.warn("[{}] {} LIMITED com valor fora da faixa {}-{} ({}): tratado como UNKNOWN",
                    id, field, min, max, l.value());
            return Limit.UNKNOWN;
        }
        return l;
    }

    /**
     * The model reads the age off the text; code turns it into an AgeGroup. An age outside
     * 0-30 years is treated like an absurd limit: downgraded to UNKNOWN, with a warning.
     */
    private AnimalProfile classifyAge(AnimalProfile p) {
        Age age = p.age();
        if (age == null || age.status() == null || !age.isKnown()) {
            age = Age.UNKNOWN;
        } else if (age.months() < 0 || age.months() > 360) {
            log.warn("[{}] age com valor fora da faixa 0-360 meses ({}): tratado como UNKNOWN", p.id(), age.months());
            age = Age.UNKNOWN;
        }
        return p.withAge(age, AgeClassifier.classify(p.species(), age));
    }

    /**
     * Deterministic guardrail: every quote must appear verbatim in the profile text (see
     * EvidenceVerifier). On the animal side no field is mandatory: UNKNOWN is legitimate
     * and has no quote, and the rules never rule out a pair on UNKNOWN.
     */
    private AnimalProfile verifyEvidence(AnimalProfile p, String sheet) {
        var result = verifier.verify(p.evidence(), sheet, Set.of());
        result.problems().forEach(problem -> log.warn("[{}] {}", p.id(), problem));
        AnimalProfile verified = p.withEvidence(result.valid());
        // Only quotes that exist in the source count when checking coherence.
        EvidenceCoherence.check(verified, verified.evidence())
                .forEach(problem -> log.warn("[{}] {}", p.id(), problem));
        return verified;
    }
}
