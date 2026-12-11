package org.petadoption.domain;

import java.util.List;

/** Uma rodada do loop de crítica, guardada para auditoria: o abrigo vê o que mudou e por quê. */
public record ReviewRound(int round, int adopterFitsAnimalScore, int animalFitsAdopterScore,
                          List<ReviewIssue> issues) {}
