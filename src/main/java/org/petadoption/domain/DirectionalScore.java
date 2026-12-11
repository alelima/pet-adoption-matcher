package org.petadoption.domain;

import java.util.List;

/** Assessment of one direction of the match (adopter→animal or animal→adopter). */
public record DirectionalScore(
        int score,
        String justification,
        List<String> strengths,
        List<String> concerns) {}
