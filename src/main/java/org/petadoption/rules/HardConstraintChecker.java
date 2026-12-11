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
 * Regras eliminatórias, em código puro.
 *
 * Por que não pedir isso ao LLM? Porque são fatos comparáveis ("NO" contra "tem um cão"):
 * um if é determinístico, grátis, testável e auditável. O LLM só entra onde há julgamento.
 *
 * Regra de ouro: só elimina com informação explícita. UNKNOWN nunca elimina;
 * vira pergunta para o abrigo (ver {@link #openQuestions}).
 */
public class HardConstraintChecker {

    public List<Dealbreaker> check(AnimalProfile a, AdopterProfile p) {
        List<Dealbreaker> out = new ArrayList<>();

        if (p.wantedSpecies() != null && !p.wantedSpecies().isEmpty()
                && !p.wantedSpecies().contains(a.species())) {
            out.add(rule("SPECIES_NOT_WANTED",
                    "Adotante procura %s; o animal é %s".formatted(p.wantedSpecies(), a.species())));
        }

        if (!p.landlordAllowsPets()) {
            out.add(rule("LANDLORD_FORBIDS_PETS", "O proprietário não permite animais"));
        }

        List<Integer> kids = nullSafe(p.kidsAges());
        if (a.goodWithKids() == Compat.NO && !kids.isEmpty()) {
            out.add(rule("NOT_GOOD_WITH_KIDS", "O animal não convive com crianças; há crianças de " + kids));
        }
        Limit minAge = limitOrUnknown(a.minKidsAge());
        if (minAge.isLimited()) {
            List<Integer> tooYoung = kids.stream().filter(age -> age < minAge.asMinimum()).toList();
            if (!tooYoung.isEmpty()) {
                out.add(rule("KIDS_TOO_YOUNG",
                        "Idade mínima %d anos; há crianças de %s".formatted(minAge.value(), tooYoung)));
            }
        }

        if (a.goodWithDogs() == Compat.NO && hasPet(p, Species.DOG)) {
            out.add(rule("NOT_GOOD_WITH_DOGS", "O animal não aceita cães; o adotante tem cão"));
        }
        if (a.goodWithCats() == Compat.NO && hasPet(p, Species.CAT)) {
            out.add(rule("NOT_GOOD_WITH_CATS", "O animal não aceita gatos; o adotante tem gato"));
        }

        if (a.okApartment() == Compat.NO && p.housing() != Housing.HOUSE) {
            out.add(rule("NOT_OK_APARTMENT", "O animal não se adapta a apartamento; moradia: " + p.housing()));
        }

        // asMaximum(): LIMITED → o valor; UNLIMITED e UNKNOWN → +∞ (nunca elimina).
        Limit maxAlone = limitOrUnknown(a.maxHoursAlone());
        if (p.hoursAlonePerDay() > maxAlone.asMaximum()) {
            out.add(rule("TOO_MANY_HOURS_ALONE",
                    "Máximo %dh sozinho; ficaria %dh".formatted(maxAlone.value(), p.hoursAlonePerDay())));
        }

        return out;
    }

    /** Transforma lacunas da ficha (UNKNOWN) que importam para ESTE adotante em perguntas. */
    public List<String> openQuestions(AnimalProfile a, AdopterProfile p) {
        List<String> q = new ArrayList<>();
        if (a.goodWithKids() == Compat.UNKNOWN && !nullSafe(p.kidsAges()).isEmpty()) {
            q.add("A ficha não diz se %s convive com crianças; o adotante tem crianças de %s."
                    .formatted(a.name(), p.kidsAges()));
        }
        if (a.goodWithDogs() == Compat.UNKNOWN && hasPet(p, Species.DOG)) {
            q.add("A ficha não diz se %s aceita cães; o adotante tem cão.".formatted(a.name()));
        }
        if (a.goodWithCats() == Compat.UNKNOWN && hasPet(p, Species.CAT)) {
            q.add("A ficha não diz se %s aceita gatos; o adotante tem gato.".formatted(a.name()));
        }
        if (a.okApartment() == Compat.UNKNOWN && p.housing() != Housing.HOUSE) {
            q.add("A ficha não diz se %s se adapta a apartamento.".formatted(a.name()));
        }
        Limit minAge = limitOrUnknown(a.minKidsAge());
        if (minAge.status() == LimitStatus.UNKNOWN && a.goodWithKids() != Compat.NO
                && !nullSafe(p.kidsAges()).isEmpty()) {
            q.add("A ficha não diz se há idade mínima para as crianças; o adotante tem crianças de %s."
                    .formatted(p.kidsAges()));
        }
        // UNKNOWN não elimina, mas também não é "tudo bem": vira pergunta.
        // Só perguntamos a partir de 6h para não encher o abrigo de perguntas triviais.
        if (limitOrUnknown(a.maxHoursAlone()).status() == LimitStatus.UNKNOWN && p.hoursAlonePerDay() >= 6) {
            q.add("%s tolera ficar %dh sozinho por dia?".formatted(a.name(), p.hoursAlonePerDay()));
        }
        return q;
    }

    /** Um perfil antigo ou incompleto sem o campo conta como "não sei", nunca como "sem limite". */
    private static Limit limitOrUnknown(Limit l) {
        return l == null ? Limit.UNKNOWN : l;
    }

    private static boolean hasPet(AdopterProfile p, Species s) {
        return nullSafe(p.currentPets()).stream().map(CurrentPet::species).anyMatch(s::equals);
    }

    private static <T> List<T> nullSafe(List<T> l) {
        return l == null ? List.of() : l;
    }

    private static Dealbreaker rule(String code, String detail) {
        return new Dealbreaker(code, detail, Source.RULE);
    }
}
