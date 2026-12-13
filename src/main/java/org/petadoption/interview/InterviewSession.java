package org.petadoption.interview;

import org.petadoption.i18n.Messages;
import org.petadoption.agent.AdopterExtractorAgent;
import org.petadoption.agent.InterviewerAgent;
import org.petadoption.domain.AdopterProfile;
import org.petadoption.domain.Enums.InterviewTopic;
import org.petadoption.guardrail.EvidenceCoherence;
import org.petadoption.guardrail.EvidenceVerifier;
import org.petadoption.guardrail.PiiRedactor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Orchestrates an interview: Respondent ⇄ guardrail ⇄ Interviewer, until all topics are
 * covered or the turn cap is hit. Then it extracts the profile from the transcript and checks
 * the evidence.
 *
 * The CODE decides when the interview is over (all topics covered, or the cap), not the model.
 * The model only reports which topics it considers covered.
 */
@Component
public class InterviewSession {

    private static final Logger log = LoggerFactory.getLogger(InterviewSession.class);

    private final String opening;

    public record Outcome(AdopterProfile profile, List<Exchange> transcript,
                          Set<InterviewTopic> missingTopics, List<String> redactions,
                          List<String> evidenceProblems) {}

    private final InterviewerAgent interviewer;
    private final AdopterExtractorAgent extractor;
    private final PiiRedactor redactor = new PiiRedactor();
    private final EvidenceVerifier verifier = new EvidenceVerifier();
    private final int maxTurns;

    public InterviewSession(InterviewerAgent interviewer, AdopterExtractorAgent extractor, Messages messages,
                            @Value("${petadoption.interview.max-turns:12}") int maxTurns) {
        this.interviewer = interviewer;
        this.extractor = extractor;
        this.maxTurns = maxTurns;
        this.opening = messages.get("interview.opening");
    }

    public Outcome run(String adopterId, Respondent respondent) {
        List<Exchange> transcript = new ArrayList<>();
        Set<InterviewTopic> covered = EnumSet.noneOf(InterviewTopic.class);
        List<String> redactions = new ArrayList<>();
        String question = opening;   // the opening is fixed: no LLM needed to say "hello"

        for (int turn = 1; turn <= maxTurns; turn++) {
            String raw = respondent.answer(question);
            if (raw == null || raw.isBlank()) break;

            // Guardrail at the boundary: the filtered text is the ONLY text that moves on.
            PiiRedactor.Result clean = redactor.redact(raw);
            if (clean.changed()) {
                log.warn("turn {}: personal data removed from the answer: {}", turn, clean.found());
                redactions.addAll(clean.found());
            }
            transcript.add(new Exchange(question, clean.text()));

            InterviewTurn next = interviewer.nextTurn(transcript);
            covered.addAll(next.coveredTopics());
            log.info("turn {}: topics covered {}/{}", turn, covered.size(), InterviewTopic.values().length);
            if (covered.containsAll(EnumSet.allOf(InterviewTopic.class))) break;
            if (next.nextQuestion() == null || next.nextQuestion().isBlank()) break;
            question = next.nextQuestion();
        }

        Set<InterviewTopic> missing = EnumSet.allOf(InterviewTopic.class);
        missing.removeAll(covered);
        if (!missing.isEmpty()) {
            log.warn("interview ended without covering {}: those profile fields may be wrong", missing);
        }

        AdopterProfile extracted = extractor.extract(transcript);

        // Quotes must appear in the transcript (already filtered by the PII guardrail).
        var check = verifier.verify(extracted.evidence(), InterviewerAgent.format(transcript));
        List<String> evidenceProblems = new ArrayList<>(check.problems());
        // Fields marked @EvidenceRequired need a quote; quoted fields must not be UNKNOWN.
        evidenceProblems.addAll(EvidenceCoherence.check(extracted.withEvidence(check.valid()), check.valid()));
        evidenceProblems.forEach(problem -> log.warn("profile of {}: {}", adopterId, problem));

        // id and name come from the system, never from the model (and never a real name).
        AdopterProfile profile = new AdopterProfile(adopterId, adopterId + " (interview)", extracted.housing(),
                extracted.hasYard(), extracted.landlordAllowsPets(), extracted.hoursAlonePerDay(), extracted.activityLevel(),
                extracted.kidsAges() == null ? List.of() : extracted.kidsAges(),
                extracted.currentPets() == null ? List.of() : extracted.currentPets(),
                extracted.experience(), extracted.wantedSpecies() == null ? List.of() : extracted.wantedSpecies(),
                extracted.expectations(), check.valid());
        return new Outcome(profile, transcript, missing, redactions, List.copyOf(evidenceProblems));
    }
}
