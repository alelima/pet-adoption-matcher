package org.petadoption.domain;

/**
 * A parte do match que exige julgamento: o contrato de saída do Matcher.
 * Saiu de dentro do MatcherAgent para o domínio porque agora outro agente (o Revisor)
 * também lê esse objeto: virou um contrato compartilhado.
 */
public record MatchAssessment(DirectionalScore adopterFitsAnimal, DirectionalScore animalFitsAdopter) {}
