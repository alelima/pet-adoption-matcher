package org.petadoption.domain;

import org.petadoption.domain.Enums.ReviewStatus;

import java.time.Instant;
import java.util.List;

/** Result for one animal × adopter pair. Decision support: the shelter makes the call. */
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
        List<String> flagsForHuman,     // e.g. extraction errors found by the Reviewer
        String model,
        Instant createdAt) {}
