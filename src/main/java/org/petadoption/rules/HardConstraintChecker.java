package org.petadoption.rules;

import org.petadoption.domain.AdopterProfile;
import org.petadoption.domain.AnimalProfile;
import org.petadoption.domain.CurrentPet;
import org.petadoption.domain.Dealbreaker;
import org.petadoption.domain.Enums.Compat;
import org.petadoption.domain.Enums.Housing;
import org.petadoption.domain.Enums.LimitStatus;
import org.petadoption.domain.Limit;
import org.petadoption.domain.Enums.Source;
import org.petadoption.domain.Enums.Species;

import java.util.ArrayList;
import java.util.List;

/**
 * Hard-constraint rules, in plain code.
 *
 * Why not ask the LLM? Because these are comparable facts ("NO" vs. "has a dog"): an if is
 * deterministic, free, testable and auditable. The LLM only steps in where judgment is needed.
 *
 * Golden rule: only rule out on explicit information. UNKNOWN never rules out a pair;
 * it becomes a question for the shelter (see {@link #openQuestions}).
 */
public class HardConstraintChecker {

    public List<Dealbreaker> check(AnimalProfile animal, AdopterProfile adopter) {
        List<Dealbreaker> dealbreakers = new ArrayList<>();

        if (adopter.wantedSpecies() != null && !adopter.wantedSpecies().isEmpty()
                && !adopter.wantedSpecies().contains(animal.species())) {
            dealbreakers.add(rule("SPECIES_NOT_WANTED",
                    "Adotante procura %s; o animal é %s".formatted(adopter.wantedSpecies(), animal.species())));
        }

        if (!adopter.landlordAllowsPets()) {
            dealbreakers.add(rule("LANDLORD_FORBIDS_PETS", "O proprietário não permite animais"));
        }

        List<Integer> kids = nullSafe(adopter.kidsAges());
        if (animal.goodWithKids() == Compat.NO && !kids.isEmpty()) {
            dealbreakers.add(rule("NOT_GOOD_WITH_KIDS", "O animal não convive com crianças; há crianças de " + kids));
        }
        Limit minAge = limitOrUnknown(animal.minKidsAge());
        if (minAge.isLimited()) {
            List<Integer> tooYoung = kids.stream().filter(age -> age < minAge.asMinimum()).toList();
            if (!tooYoung.isEmpty()) {
                dealbreakers.add(rule("KIDS_TOO_YOUNG",
                        "Idade mínima %d anos; há crianças de %s".formatted(minAge.value(), tooYoung)));
            }
        }

        if (animal.goodWithDogs() == Compat.NO && hasPet(adopter, Species.DOG)) {
            dealbreakers.add(rule("NOT_GOOD_WITH_DOGS", "O animal não aceita cães; o adotante tem cão"));
        }
        if (animal.goodWithCats() == Compat.NO && hasPet(adopter, Species.CAT)) {
            dealbreakers.add(rule("NOT_GOOD_WITH_CATS", "O animal não aceita gatos; o adotante tem gato"));
        }

        if (animal.okApartment() == Compat.NO && adopter.housing() != Housing.HOUSE) {
            dealbreakers.add(rule("NOT_OK_APARTMENT", "O animal não se adapta a apartamento; moradia: " + adopter.housing()));
        }

        // asMaximum(): LIMITED → the value; UNLIMITED and UNKNOWN → +∞ (never rules out).
        Limit maxAlone = limitOrUnknown(animal.maxHoursAlone());
        if (adopter.hoursAlonePerDay() > maxAlone.asMaximum()) {
            dealbreakers.add(rule("TOO_MANY_HOURS_ALONE",
                    "Máximo %dh sozinho; ficaria %dh".formatted(maxAlone.value(), adopter.hoursAlonePerDay())));
        }

        return dealbreakers;
    }

    /** Turns gaps in the profile (UNKNOWN) that matter for THIS adopter into questions. */
    public List<String> openQuestions(AnimalProfile animal, AdopterProfile adopter) {
        List<String> questions = new ArrayList<>();
        if (animal.goodWithKids() == Compat.UNKNOWN && !nullSafe(adopter.kidsAges()).isEmpty()) {
            questions.add("A ficha não diz se %s convive com crianças; o adotante tem crianças de %s."
                    .formatted(animal.name(), adopter.kidsAges()));
        }
        if (animal.goodWithDogs() == Compat.UNKNOWN && hasPet(adopter, Species.DOG)) {
            questions.add("A ficha não diz se %s aceita cães; o adotante tem cão.".formatted(animal.name()));
        }
        if (animal.goodWithCats() == Compat.UNKNOWN && hasPet(adopter, Species.CAT)) {
            questions.add("A ficha não diz se %s aceita gatos; o adotante tem gato.".formatted(animal.name()));
        }
        if (animal.okApartment() == Compat.UNKNOWN && adopter.housing() != Housing.HOUSE) {
            questions.add("A ficha não diz se %s se adapta a apartamento.".formatted(animal.name()));
        }
        Limit minAge = limitOrUnknown(animal.minKidsAge());
        if (minAge.status() == LimitStatus.UNKNOWN && animal.goodWithKids() != Compat.NO
                && !nullSafe(adopter.kidsAges()).isEmpty()) {
            questions.add("A ficha não diz se há idade mínima para as crianças; o adotante tem crianças de %s."
                    .formatted(adopter.kidsAges()));
        }
        // UNKNOWN doesn't rule out, but it isn't "fine" either: it becomes a question.
        // We only ask from 6h up, so the shelter isn't flooded with trivial questions.
        if (limitOrUnknown(animal.maxHoursAlone()).status() == LimitStatus.UNKNOWN && adopter.hoursAlonePerDay() >= 6) {
            questions.add("%s tolera ficar %dh sozinho por dia?".formatted(animal.name(), adopter.hoursAlonePerDay()));
        }
        return questions;
    }

    /** An old or incomplete profile missing the field counts as "don't know", never as "no limit". */
    private static Limit limitOrUnknown(Limit limit) {
        return limit == null ? Limit.UNKNOWN : limit;
    }

    private static boolean hasPet(AdopterProfile adopter, Species species) {
        return nullSafe(adopter.currentPets()).stream().map(CurrentPet::species).anyMatch(species::equals);
    }

    private static <T> List<T> nullSafe(List<T> list) {
        return list == null ? List.of() : list;
    }

    private static Dealbreaker rule(String code, String detail) {
        return new Dealbreaker(code, detail, Source.RULE);
    }
}
