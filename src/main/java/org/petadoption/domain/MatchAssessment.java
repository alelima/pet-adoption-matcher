package org.petadoption.domain;

/**
 * The part of the match that needs judgment: the Matcher's output contract.
 * It moved from inside MatcherAgent to the domain because another agent (the Reviewer)
 * now reads it too: it became a shared contract.
 */
public record MatchAssessment(DirectionalScore adopterFitsAnimal, DirectionalScore animalFitsAdopter) {}
