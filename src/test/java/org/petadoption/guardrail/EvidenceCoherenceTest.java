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
                .containsExactly("campo goodWithCats tem citação, mas ficou UNKNOWN");
    }

    @Test
    void unknownFieldNameIsReported() {
        var evidence = List.of(new Evidence("cats", "Il pourrait cohabiter avec un autre chat calme"));
        assertThat(EvidenceCoherence.check(minou(Compat.YES, Age.ofYears(7)), evidence))
                .containsExactly("evidência com nome de campo desconhecido: \"cats\"");
    }

    @Test
    void limitAndAgeUnknownStatesAreRecognized() {
        var evidence = List.of(new Evidence("age", "environ 7 ans"), new Evidence("maxHoursAlone", "x"));
        assertThat(EvidenceCoherence.check(minou(Compat.YES, Age.UNKNOWN), evidence))
                .containsExactly("campo age tem citação, mas ficou UNKNOWN",
                        "campo maxHoursAlone tem citação, mas ficou UNKNOWN");
    }

    @Test
    void coherentProfilePasses() {
        var evidence = List.of(new Evidence("goodWithCats", "chat calme"), new Evidence("age", "environ 7 ans"),
                new Evidence("restrictions", "SANS CHIEN"));
        assertThat(EvidenceCoherence.check(minou(Compat.YES, Age.ofYears(7)), evidence)).isEmpty();
    }
}
