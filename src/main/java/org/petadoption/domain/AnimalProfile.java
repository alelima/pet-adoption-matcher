package org.petadoption.domain;

import org.petadoption.domain.Enums.*;

import java.util.List;

/** Saída do Extrator: o perfil estruturado de um animal, extraído da ficha em texto livre. */
public record AnimalProfile(
        String id,
        String name,
        Species species,
        AgeGroup ageGroup,
        Size size,
        EnergyLevel energyLevel,
        Compat goodWithKids,
        Limit minKidsAge,
        Compat goodWithDogs,
        Compat goodWithCats,
        Compat okApartment,
        Compat needsExperiencedOwner,
        Limit maxHoursAlone,
        List<String> healthNeeds,
        List<String> restrictions,
        // Traços de personalidade ("afetuoso", "tímido no início", "segue o dono pela casa").
        // Texto livre de propósito: temperamento é nuance, não cabe num enum. Não é usado pelas
        // regras, só pelo Matcher, que julga se combina com as expectativas do adotante.
        List<String> temperament,
        List<Evidence> evidence,
        String sourceLanguage) {

    // "Withers": a única cópia campo a campo do record fica aqui. Quem precisa mudar um campo
    // chama withX(...) em vez de repetir o construtor inteiro (e esquecer um campo novo).

    /** O LLM não deve decidir o id: ele vem do nome do arquivo. */
    public AnimalProfile withId(String newId) {
        return new AnimalProfile(newId, name, species, ageGroup, size, energyLevel, goodWithKids,
                minKidsAge, goodWithDogs, goodWithCats, okApartment, needsExperiencedOwner,
                maxHoursAlone, healthNeeds, restrictions, temperament, evidence, sourceLanguage);
    }

    public AnimalProfile withLimits(Limit newMinKidsAge, Limit newMaxHoursAlone) {
        return new AnimalProfile(id, name, species, ageGroup, size, energyLevel, goodWithKids,
                newMinKidsAge, goodWithDogs, goodWithCats, okApartment, needsExperiencedOwner,
                newMaxHoursAlone, healthNeeds, restrictions, temperament, evidence, sourceLanguage);
    }

    public AnimalProfile withEvidence(List<Evidence> newEvidence) {
        return new AnimalProfile(id, name, species, ageGroup, size, energyLevel, goodWithKids,
                minKidsAge, goodWithDogs, goodWithCats, okApartment, needsExperiencedOwner,
                maxHoursAlone, healthNeeds, restrictions, temperament, newEvidence, sourceLanguage);
    }
}
