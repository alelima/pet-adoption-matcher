package org.petadoption.domain;

/** The hard-constraint rules, one per way a pair can be ruled out. See HardConstraintChecker. */
public enum DealbreakerRule {
    SPECIES_NOT_WANTED,
    LANDLORD_FORBIDS_PETS,
    NOT_GOOD_WITH_KIDS,
    KIDS_TOO_YOUNG,
    NOT_GOOD_WITH_DOGS,
    NOT_GOOD_WITH_CATS,
    NOT_OK_APARTMENT,
    TOO_MANY_HOURS_ALONE,
    EXPERIENCE_REQUIRED
}
