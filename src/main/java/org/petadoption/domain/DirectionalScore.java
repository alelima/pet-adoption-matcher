package org.petadoption.domain;

import java.util.List;

/** Avaliação de uma direção do match (adotante→animal ou animal→adotante). */
public record DirectionalScore(
        int score,
        String justification,
        List<String> strengths,
        List<String> concerns) {}
