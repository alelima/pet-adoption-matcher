package org.petadoption.interview;

/** A question and its answer (already filtered by the guardrail). */
public record Exchange(String question, String answer) {}
