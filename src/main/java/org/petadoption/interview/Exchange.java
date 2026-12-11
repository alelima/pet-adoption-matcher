package org.petadoption.interview;

/** Uma pergunta e a resposta (já filtrada pelo guardrail). */
public record Exchange(String question, String answer) {}
