package org.petadoption.rules;

import org.petadoption.domain.*;
import org.petadoption.domain.Enums.*;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * "This pair must NEVER match" cases. Since the rules are plain code, they can be tested
 * deterministically, with no LLM and no cost.
 */
class HardConstraintCheckerTest {

    private final HardConstraintChecker checker = new HardConstraintChecker();

    private static AnimalProfile cat(Compat dogs, Limit minKidsAge) {
        return cat(dogs, minKidsAge, Limit.UNKNOWN);
    }

    private static AnimalProfile cat(Compat dogs, Limit minKidsAge, Limit maxHoursAlone) {
        return new AnimalProfile("minou", "Minou", Species.CAT, Age.ofYears(7), AgeGroup.ADULT, Size.MEDIUM,
                EnergyLevel.LOW, Compat.YES, minKidsAge, dogs, Compat.UNKNOWN, Compat.YES,
                Compat.NO, maxHoursAlone, List.of(), List.of(), List.of(), List.of(), "fr");
    }

    private static AdopterProfile aloneFor(int hours) {
        return new AdopterProfile("x", "X", Housing.HOUSE, false, true, hours, EnergyLevel.MEDIUM,
                List.of(), List.of(), Experience.SOME, List.of(Species.CAT), "", null);
    }

    private static AdopterProfile adopter(Housing housing, List<Integer> kids, List<CurrentPet> pets) {
        return new AdopterProfile("x", "X", housing, false, true, 4, EnergyLevel.MEDIUM,
                kids, pets, Experience.SOME, List.of(Species.CAT, Species.DOG), "", null);
    }

    private static List<String> codes(List<Dealbreaker> d) {
        return d.stream().map(Dealbreaker::rule).toList();
    }

    @Test
    void catThatHatesDogsNeverMatchesHomeWithDog() {
        var result = checker.check(cat(Compat.NO, Limit.UNKNOWN),
                adopter(Housing.HOUSE, List.of(), List.of(new CurrentPet(Species.DOG, "labrador"))));
        assertThat(codes(result)).containsExactly("NOT_GOOD_WITH_DOGS");
    }

    @Test
    void kidsBelowMinimumAgeAreEliminatory() {
        var result = checker.check(cat(Compat.YES, Limit.of(10)), adopter(Housing.HOUSE, List.of(4, 12), List.of()));
        assertThat(codes(result)).containsExactly("KIDS_TOO_YOUNG");
    }

    @Test
    void unknownNeverEliminatesButBecomesAQuestion() {
        var cat = cat(Compat.UNKNOWN, Limit.UNKNOWN);
        var p = adopter(Housing.APARTMENT, List.of(), List.of(
                new CurrentPet(Species.DOG, "velhinho"), new CurrentPet(Species.CAT, "calmo")));
        assertThat(checker.check(cat, p)).isEmpty();
        assertThat(checker.openQuestions(cat, p)).hasSize(2);
    }

    @Test
    void landlordRefusalEliminatesEverything() {
        var p = new AdopterProfile("x", "X", Housing.APARTMENT, false, false, 4, EnergyLevel.LOW,
                List.of(), List.of(), Experience.NONE, List.of(Species.CAT), "", null);
        assertThat(codes(checker.check(cat(Compat.YES, Limit.UNKNOWN), p))).containsExactly("LANDLORD_FORBIDS_PETS");
    }

    @Test
    void unwantedSpeciesIsEliminatory() {
        var p = new AdopterProfile("x", "X", Housing.HOUSE, true, true, 4, EnergyLevel.HIGH,
                List.of(), List.of(), Experience.SOME, List.of(Species.DOG), "", null);
        assertThat(codes(checker.check(cat(Compat.YES, Limit.UNKNOWN), p))).containsExactly("SPECIES_NOT_WANTED");
    }

    // --- The three states of a limit (the maxHoursAlone = 0 regression) ---

    @Test
    void limitedHoursAloneEliminatesWhenExceeded() {
        var result = checker.check(cat(Compat.YES, Limit.UNKNOWN, Limit.of(6)), aloneFor(8));
        assertThat(codes(result)).containsExactly("TOO_MANY_HOURS_ALONE");
    }

    @Test
    void unlimitedHoursAloneNeverEliminatesNorAsks() {
        var cat = cat(Compat.YES, Limit.UNKNOWN, Limit.UNLIMITED);
        var p = aloneFor(10);
        assertThat(checker.check(cat, p)).isEmpty();
        assertThat(checker.openQuestions(cat, p)).isEmpty();
    }

    @Test
    void unknownHoursAloneNeverEliminatesButAsks() {
        var cat = cat(Compat.YES, Limit.UNKNOWN, Limit.UNKNOWN);
        var p = aloneFor(10);
        assertThat(checker.check(cat, p)).isEmpty();
        assertThat(checker.openQuestions(cat, p)).singleElement().asString().contains("10h");
    }

    @Test
    void missingLimitFieldIsTreatedAsUnknownNotUnlimited() {
        var cat = cat(Compat.YES, null, null);
        var p = aloneFor(10);
        assertThat(checker.check(cat, p)).isEmpty();
        assertThat(checker.openQuestions(cat, p)).hasSize(1);
    }
}
