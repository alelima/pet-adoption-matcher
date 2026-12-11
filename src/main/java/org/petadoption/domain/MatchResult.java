package org.petadoption.domain;

import org.petadoption.domain.Enums.ReviewStatus;

import java.time.Instant;
import java.util.List;

/** Resultado de um par animal × adotante. Apoio à decisão: quem decide é o abrigo. */
public record MatchResult(
        String animalId,
        String adopterId,
        boolean eligible,
        List<Dealbreaker> dealbreakers,
        DirectionalScore adopterFitsAnimal,
        DirectionalScore animalFitsAdopter,
        int overallScore,
        List<String> openQuestions,
        ReviewStatus reviewStatus,
        List<ReviewRound> reviewHistory,
        List<String> flagsForHuman,     // ex.: erros de extração que o Revisor achou
        String model,
        Instant createdAt) {}
