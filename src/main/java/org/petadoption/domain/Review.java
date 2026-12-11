package org.petadoption.domain;

import java.util.List;

/**
 * Saída do Revisor. Repare que não há um campo "aprovado/reprovado": o Revisor só OBSERVA
 * e aponta problemas. Quem DECIDE se o trabalho volta ao Matcher é o código (ReviewLoop).
 */
public record Review(List<ReviewIssue> issues, String feedbackForMatcher) {}
