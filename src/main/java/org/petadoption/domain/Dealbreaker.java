package org.petadoption.domain;

import org.petadoption.domain.Enums.Source;

/** Incompatibilidade eliminatória. {@code rule} é um código estável, bom para testes e métricas. */
public record Dealbreaker(String rule, String detail, Source source) {}
