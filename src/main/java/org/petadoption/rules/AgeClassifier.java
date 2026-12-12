package org.petadoption.rules;

import org.petadoption.domain.Age;
import org.petadoption.domain.Enums.AgeGroup;
import org.petadoption.domain.Enums.Species;

/**
 * Age in months → AgeGroup, per species. Plain code, for the same reason as the
 * hard-constraint rules: "7 years is ADULT" is a rule, not a judgment.
 *
 * When this was left to the LLM, the prompt gave no thresholds and also forbade deductions,
 * so the model answered UNKNOWN for "environ 7 ans". Now the model only copies the number.
 *
 * Thresholds are a simplification for a study project (real shelters vary, and large dogs
 * age faster than small ones). Changing them is a one-line, tested change.
 */
public final class AgeClassifier {

    private AgeClassifier() {}

    /** Upper bounds, in months, exclusive: [BABY, YOUNG, ADULT); anything above is SENIOR. */
    private record Thresholds(int baby, int young, int adult) {}

    private static final Thresholds CAT = new Thresholds(6, 24, 132);   // senior from 11 years
    private static final Thresholds DOG = new Thresholds(6, 24, 96);    // senior from 8 years

    public static AgeGroup classify(Species species, Age age) {
        if (age == null || !age.isKnown()) return AgeGroup.UNKNOWN;
        Thresholds t = switch (species) {
            case CAT -> CAT;
            case DOG -> DOG;
            case null, default -> null;   // no thresholds for rabbits and others yet
        };
        if (t == null) return AgeGroup.UNKNOWN;
        int m = age.months();
        if (m < t.baby()) return AgeGroup.BABY;
        if (m < t.young()) return AgeGroup.YOUNG;
        if (m < t.adult()) return AgeGroup.ADULT;
        return AgeGroup.SENIOR;
    }
}
