package org.petadoption.domain;

import org.petadoption.domain.Enums.*;

import java.util.List;

/** Perfil do adotante. Na Fase 1 é escrito à mão (sempre fictício). */
public record AdopterProfile(
        String id,
        String displayName,
        Housing housing,
        boolean hasYard,
        boolean landlordAllowsPets,
        int hoursAlonePerDay,
        EnergyLevel activityLevel,
        List<Integer> kidsAges,
        List<CurrentPet> currentPets,
        Experience experience,
        List<Species> wantedSpecies,
        String expectations,
        // Fase 2: citações da transcrição da entrevista. Null em perfis escritos à mão.
        List<Evidence> evidence) {

    public AdopterProfile withEvidence(List<Evidence> newEvidence) {
        return new AdopterProfile(id, displayName, housing, hasYard, landlordAllowsPets, hoursAlonePerDay,
                activityLevel, kidsAges, currentPets, experience, wantedSpecies, expectations, newEvidence);
    }
}
