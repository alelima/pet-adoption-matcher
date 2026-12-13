package org.petadoption.domain;

import org.petadoption.domain.Enums.*;

import java.util.List;

/** Extractor output: an animal's structured profile, extracted from its free-text profile. */
public record AnimalProfile(
        String id,
        String name,
        @EvidenceRequired Species species,
        Age age,
        // Computed by code from species + age (AgeClassifier). The model is told to leave it
        // UNKNOWN, and whatever it writes is overwritten, like the id.
        AgeGroup ageGroup,
        Size size,
        EnergyLevel energyLevel,
        @EvidenceRequired Compat goodWithKids,
        @EvidenceRequired Limit minKidsAge,
        @EvidenceRequired Compat goodWithDogs,
        @EvidenceRequired Compat goodWithCats,
        @EvidenceRequired Compat okApartment,
        Compat needsExperiencedOwner,
        @EvidenceRequired Limit maxHoursAlone,
        List<String> healthNeeds,
        List<String> restrictions,
        // Personality traits ("affectionate", "shy at first", "follows you around the house").
        // Free text on purpose: temperament is nuance and doesn't fit an enum. The rules don't use
        // it; only the Matcher does, to judge whether it fits the adopter's expectations.
        List<String> temperament,
        List<Evidence> evidence,
        String sourceLanguage) {

    // "Withers": the only field-by-field copy of the record lives here. Callers that need to
    // change one field call withX(...) instead of repeating the whole constructor (and forgetting
    // a new field).

    /** The LLM must not decide the id: it comes from the file name. */
    public AnimalProfile withId(String newId) {
        return new AnimalProfile(newId, name, species, age, ageGroup, size, energyLevel, goodWithKids,
                minKidsAge, goodWithDogs, goodWithCats, okApartment, needsExperiencedOwner,
                maxHoursAlone, healthNeeds, restrictions, temperament, evidence, sourceLanguage);
    }

    public AnimalProfile withAge(Age newAge, AgeGroup newAgeGroup) {
        return new AnimalProfile(id, name, species, newAge, newAgeGroup, size, energyLevel, goodWithKids,
                minKidsAge, goodWithDogs, goodWithCats, okApartment, needsExperiencedOwner,
                maxHoursAlone, healthNeeds, restrictions, temperament, evidence, sourceLanguage);
    }

    public AnimalProfile withLimits(Limit newMinKidsAge, Limit newMaxHoursAlone) {
        return new AnimalProfile(id, name, species, age, ageGroup, size, energyLevel, goodWithKids,
                newMinKidsAge, goodWithDogs, goodWithCats, okApartment, needsExperiencedOwner,
                newMaxHoursAlone, healthNeeds, restrictions, temperament, evidence, sourceLanguage);
    }

    public AnimalProfile withEvidence(List<Evidence> newEvidence) {
        return new AnimalProfile(id, name, species, age, ageGroup, size, energyLevel, goodWithKids,
                minKidsAge, goodWithDogs, goodWithCats, okApartment, needsExperiencedOwner,
                maxHoursAlone, healthNeeds, restrictions, temperament, newEvidence, sourceLanguage);
    }
}
