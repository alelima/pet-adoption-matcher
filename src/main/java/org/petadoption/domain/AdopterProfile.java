package org.petadoption.domain;

import org.petadoption.domain.Enums.*;

import java.util.List;

/** Adopter profile. Written by hand in Phase 1 (always fictional), extracted from an interview in Phase 2. */
public record AdopterProfile(
        String id,
        String displayName,
        @EvidenceRequired Housing housing,
        boolean hasYard,
        @EvidenceRequired boolean landlordAllowsPets,
        @EvidenceRequired int hoursAlonePerDay,
        EnergyLevel activityLevel,
        @EvidenceRequired List<Integer> kidsAges,
        @EvidenceRequired List<CurrentPet> currentPets,
        @EvidenceRequired Experience experience,
        @EvidenceRequired List<Species> wantedSpecies,
        String expectations,
        // Phase 2: quotes from the interview transcript. Null for hand-written profiles.
        List<Evidence> evidence) {

    public AdopterProfile withEvidence(List<Evidence> newEvidence) {
        return new AdopterProfile(id, displayName, housing, hasYard, landlordAllowsPets, hoursAlonePerDay,
                activityLevel, kidsAges, currentPets, experience, wantedSpecies, expectations, newEvidence);
    }
}
