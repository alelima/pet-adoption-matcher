package org.petadoption.interview;

import org.petadoption.domain.Enums.InterviewTopic;

import java.util.List;

/** The Interviewer's output contract for each turn. */
public record InterviewTurn(List<InterviewTopic> coveredTopics, String nextQuestion) {}
