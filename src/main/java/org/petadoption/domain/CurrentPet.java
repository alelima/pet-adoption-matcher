package org.petadoption.domain;

import org.petadoption.domain.Enums.Species;

public record CurrentPet(Species species, String notes) {}
