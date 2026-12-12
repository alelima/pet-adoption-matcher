package org.petadoption.domain;

import java.util.List;

/** One round of the critique loop, kept for auditing: the shelter sees what changed and why. */
public record ReviewRound(int round, int adopterFitsAnimalScore, int animalFitsAdopterScore,
                          List<ReviewIssue> issues) {}
