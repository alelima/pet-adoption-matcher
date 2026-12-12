package org.petadoption.guardrail;

import org.junit.jupiter.api.Test;
import org.petadoption.domain.*;
import org.petadoption.domain.Enums.*;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EvidenceCoherenceTest {

    private static AnimalProfile minou(Compat goodWithCats, Age age) {
        return new AnimalProfile("minou", "Minou", Species.CAT, age, AgeGroup.UNKNOWN, Size.UNKNOWN,
                EnergyLevel.LOW, Compat.YES, Limit.of(10), Compat.NO, goodWithCats, Compat.YES,
                Compat.UNKNOWN, Limit.UNKNOWN, List.of(), List.of(), List.of(), List.of(), "fr");
    }

    @Test
    void quotedFieldLeftUnknownIsReported() {
        // What happened to Minou: the model quoted the cats sentence and still answered UNKNOWN.
        var evidence = List.of(new Evidence("goodWithCats", "Il pourrait cohabiter avec un autre chat calme"));
        assertThat(EvidenceCoherence.check(minou(Compat.UNKNOWN, Age.ofYears(7)), evidence))
                .containsExactly("field goodWithCats has a quote but was left UNKNOWN");
    }

    @Test
    void unknownFieldNameIsReported() {
        var evidence = List.of(new Evidence("cats", "Il pourrait cohabiter avec un autre chat calme"));
        assertThat(EvidenceCoherence.check(minou(Compat.YES, Age.ofYears(7)), evidence))
                .containsExactly("evidence names an unknown field: \"cats\"");
    }

    @Test
    void limitAndAgeUnknownStatesAreRecognized() {
        var evidence = List.of(new Evidence("age", "environ 7 ans"), new Evidence("maxHoursAlone", "x"));
        assertThat(EvidenceCoherence.check(minou(Compat.YES, Age.UNKNOWN), evidence))
                .containsExactly("field age has a quote but was left UNKNOWN",
                        "field maxHoursAlone has a quote but was left UNKNOWN");
    }

    @Test
    void coherentProfilePasses() {
        var evidence = List.of(new Evidence("goodWithCats", "chat calme"), new Evidence("age", "environ 7 ans"),
                new Evidence("restrictions", "SANS CHIEN"));
        assertThat(EvidenceCoherence.check(minou(Compat.YES, Age.ofYears(7)), evidence)).isEmpty();
    }
}
