package org.petadoption.interview;

import org.petadoption.domain.Enums.InterviewTopic;

import java.util.List;

/** Contrato de saída do Entrevistador a cada turno. */
public record InterviewTurn(List<InterviewTopic> coveredTopics, String nextQuestion) {}
