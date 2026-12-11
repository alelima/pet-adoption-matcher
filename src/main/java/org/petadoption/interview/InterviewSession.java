package org.petadoption.interview;

import org.petadoption.agent.AdopterExtractorAgent;
import org.petadoption.agent.InterviewerAgent;
import org.petadoption.domain.AdopterProfile;
import org.petadoption.domain.Enums.InterviewTopic;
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
 * Orquestra uma entrevista: Respondent ⇄ guardrail ⇄ Entrevistador, até cobrir os assuntos
 * ou atingir o teto de turnos. Depois extrai o perfil da transcrição e confere as evidências.
 *
 * Quem decide que a entrevista acabou é o CÓDIGO (todos os assuntos cobertos, ou teto),
 * não o modelo. O modelo só informa quais assuntos considera cobertos.
 */
@Component
public class InterviewSession {

    private static final Logger log = LoggerFactory.getLogger(InterviewSession.class);

    static final String OPENING = "Olá! Obrigado pelo interesse em adotar. Para começar: você mora em "
            + "casa, apartamento ou condomínio? E é próprio ou alugado?";

    public record Outcome(AdopterProfile profile, List<Exchange> transcript,
                          Set<InterviewTopic> missingTopics, List<String> redactions,
                          List<String> evidenceProblems) {}

    /** Campos que decidem eliminatórias: um valor sem citação aqui é suspeito. */
    static final Set<String> CRITICAL_FIELDS = Set.of(
            "housing", "landlordAllowsPets", "hoursAlonePerDay", "kidsAges", "currentPets", "wantedSpecies");

    private final InterviewerAgent interviewer;
    private final AdopterExtractorAgent extractor;
    private final PiiRedactor redactor = new PiiRedactor();
    private final EvidenceVerifier verifier = new EvidenceVerifier();
    private final int maxTurns;

    public InterviewSession(InterviewerAgent interviewer, AdopterExtractorAgent extractor,
                            @Value("${petadoption.interview.max-turns:12}") int maxTurns) {
        this.interviewer = interviewer;
        this.extractor = extractor;
        this.maxTurns = maxTurns;
    }

    public Outcome run(String adopterId, Respondent respondent) {
        List<Exchange> transcript = new ArrayList<>();
        Set<InterviewTopic> covered = EnumSet.noneOf(InterviewTopic.class);
        List<String> redactions = new ArrayList<>();
        String question = OPENING;   // a abertura é fixa: não precisa de LLM para dizer "olá"

        for (int turn = 1; turn <= maxTurns; turn++) {
            String raw = respondent.answer(question);
            if (raw == null || raw.isBlank()) break;

            // Guardrail na fronteira: o texto filtrado é o ÚNICO que segue adiante.
            PiiRedactor.Result clean = redactor.redact(raw);
            if (clean.changed()) {
                log.warn("turno {}: dados pessoais removidos da resposta: {}", turn, clean.found());
                redactions.addAll(clean.found());
            }
            transcript.add(new Exchange(question, clean.text()));

            InterviewTurn next = interviewer.nextTurn(transcript);
            covered.addAll(next.coveredTopics());
            log.info("turno {}: assuntos cobertos {}/{}", turn, covered.size(), InterviewTopic.values().length);
            if (covered.containsAll(EnumSet.allOf(InterviewTopic.class))) break;
            if (next.nextQuestion() == null || next.nextQuestion().isBlank()) break;
            question = next.nextQuestion();
        }

        Set<InterviewTopic> missing = EnumSet.allOf(InterviewTopic.class);
        missing.removeAll(covered);
        if (!missing.isEmpty()) {
            log.warn("entrevista terminou sem cobrir {}: esses campos do perfil podem estar errados", missing);
        }

        AdopterProfile p = extractor.extract(transcript);

        // As citações precisam existir na transcrição (já filtrada pelo guardrail de PII).
        var check = verifier.verify(p.evidence(), InterviewerAgent.format(transcript), CRITICAL_FIELDS);
        check.problems().forEach(problem -> log.warn("perfil de {}: {}", adopterId, problem));

        // id e nome vêm do sistema, nunca do modelo (e nunca um nome real).
        AdopterProfile profile = new AdopterProfile(adopterId, adopterId + " (entrevista)", p.housing(),
                p.hasYard(), p.landlordAllowsPets(), p.hoursAlonePerDay(), p.activityLevel(),
                p.kidsAges() == null ? List.of() : p.kidsAges(),
                p.currentPets() == null ? List.of() : p.currentPets(),
                p.experience(), p.wantedSpecies() == null ? List.of() : p.wantedSpecies(),
                p.expectations(), check.valid());
        return new Outcome(profile, transcript, missing, redactions, check.problems());
    }
}
