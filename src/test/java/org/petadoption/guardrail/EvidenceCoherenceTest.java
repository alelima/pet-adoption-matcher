package org.petadoption.guardrail;

import org.junit.jupiter.api.Test;
import org.petadoption.domain.*;
import org.petadoption.domain.Enums.*;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EvidenceCoherenceTest {

    private static AnimalProfile minou(Compat goodWithCats, Age age) {
        return new AnimalProfile("minou", "Minou", Species.CAT, age, AgeGroup.UNKNOWN, Size.UNKNOWN,
                EnergyLevel.LOW, Compat.YES, Limit.of(10), Compat.NO, goodWithCats, Compat.YES,
                ExperienceNeed.UNKNOWN, Limit.UNKNOWN, List.of(), List.of(), List.of(), List.of(), "fr");
    }

    /** Quotes for the @EvidenceRequired fields that minou() fills in, except goodWithCats. */
    private static List<Evidence> requiredQuotesPlus(Evidence... more) {
        var evidence = new ArrayList<>(List.of(
                new Evidence("species", "Minou, chat"),
                new Evidence("goodWithKids", "enfants de plus de 10 ans"),
                new Evidence("minKidsAge", "enfants de plus de 10 ans"),
                new Evidence("goodWithDogs", "SANS CHIEN"),
                new Evidence("okApartment", "parfait pour un appartement")));
        evidence.addAll(List.of(more));
        return evidence;
    }

    @Test
    void quotedFieldLeftUnknownIsReported() {
        // What happened to Minou: the model quoted the cats sentence and still answered UNKNOWN.
        var evidence = requiredQuotesPlus(new Evidence("goodWithCats", "Il pourrait cohabiter avec un autre chat calme"));
        assertThat(EvidenceCoherence.check(minou(Compat.UNKNOWN, Age.ofYears(7)), evidence))
                .containsExactly("field goodWithCats has a quote but was left UNKNOWN");
    }

    @Test
    void unknownFieldNameIsReported() {
        // The quote under a nickname also leaves the real field without a quote.
        var evidence = requiredQuotesPlus(new Evidence("cats", "Il pourrait cohabiter avec un autre chat calme"));
        assertThat(EvidenceCoherence.check(minou(Compat.YES, Age.ofYears(7)), evidence))
                .containsExactly("evidence names an unknown field: \"cats\"",
                        "field goodWithCats has a value but no quote from the source");
    }

    @Test
    void limitAndAgeUnknownStatesAreRecognized() {
        var evidence = requiredQuotesPlus(new Evidence("goodWithCats", "chat calme"),
                new Evidence("age", "environ 7 ans"), new Evidence("maxHoursAlone", "x"));
        assertThat(EvidenceCoherence.check(minou(Compat.YES, Age.UNKNOWN), evidence))
                .containsExactly("field age has a quote but was left UNKNOWN",
                        "field maxHoursAlone has a quote but was left UNKNOWN");
    }

    @Test
    void coherentProfilePasses() {
        // maxHoursAlone is @EvidenceRequired but UNKNOWN: it claims nothing, so it needs no quote.
        var evidence = requiredQuotesPlus(new Evidence("goodWithCats", "chat calme"),
                new Evidence("age", "environ 7 ans"), new Evidence("restrictions", "SANS CHIEN"));
        assertThat(EvidenceCoherence.check(minou(Compat.YES, Age.ofYears(7)), evidence)).isEmpty();
    }

    @Test
    void valuesThatCanRuleOutAPairNeedAQuote() {
        // The extractor without reasoning: right values, but only two quotes left, neither for a
        // field that the dealbreaker rules read.
        var evidence = List.of(new Evidence("age", "environ 7 ans"),
                new Evidence("energyLevel", "calme et affectueux"));
        assertThat(EvidenceCoherence.check(minou(Compat.YES, Age.ofYears(7)), evidence))
                .containsExactly(
                        "field species has a value but no quote from the source",
                        "field goodWithKids has a value but no quote from the source",
                        "field minKidsAge has a value but no quote from the source",
                        "field goodWithDogs has a value but no quote from the source",
                        "field goodWithCats has a value but no quote from the source",
                        "field okApartment has a value but no quote from the source");
    }

    @Test
    void adopterDealbreakerFieldsNeedAQuoteToo() {
        // An empty list ("no kids") is a claim the rules act on, so it needs a quote as well.
        var adopter = new AdopterProfile("marc", "marc", Housing.HOUSE, true, true, 4, EnergyLevel.HIGH,
                List.of(), List.of(new CurrentPet(Species.DOG, "Luna")), Experience.EXPERIENCED,
                List.of(Species.DOG), "", null);
        var evidence = List.of(
                new Evidence("housing", "j'habite une maison"),
                new Evidence("landlordAllowsPets", "je suis propriétaire"),
                new Evidence("hoursAlonePerDay", "quatre heures"),
                new Evidence("currentPets", "une chienne, Luna"));
        assertThat(EvidenceCoherence.check(adopter, evidence))
                .containsExactly("field kidsAges has a value but no quote from the source",
                        "field experience has a value but no quote from the source",
                        "field wantedSpecies has a value but no quote from the source");
    }
}
