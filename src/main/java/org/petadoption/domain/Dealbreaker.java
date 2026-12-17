package org.petadoption.domain;

import org.petadoption.domain.Enums.Source;

/** A ruling-out incompatibility. {@code rule} is a stable code, handy for tests and metrics. */
public record Dealbreaker(DealbreakerRule rule, String detail, Source source) {}
