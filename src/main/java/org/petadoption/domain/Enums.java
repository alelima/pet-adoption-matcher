package org.petadoption.domain;

/**
 * Enums shared by the profiles. They live together to make the study easier to read;
 * in a larger project each one would get its own file.
 */
public final class Enums {
    private Enums() {}

    public enum Species { DOG, CAT, RABBIT, OTHER }

    public enum AgeGroup { BABY, YOUNG, ADULT, SENIOR, UNKNOWN }

    /** Whether the profile states an age. An approximate age ("environ 7 ans") counts as KNOWN. */
    public enum AgeStatus { KNOWN, UNKNOWN }

    public enum Size { SMALL, MEDIUM, LARGE, UNKNOWN }

    public enum EnergyLevel { LOW, MEDIUM, HIGH, UNKNOWN }

    /** Three states on purpose: missing information is NOT compatibility. */
    public enum Compat { YES, NO, UNKNOWN }

    /**
     * State of a numeric limit in the profile. Separates three situations a bare number mixes
     * up: a stated limit, a stated absence of limit, and silence in the profile.
     */
    public enum LimitStatus { LIMITED, UNLIMITED, UNKNOWN }

    public enum Housing { HOUSE, APARTMENT, CONDO }

    /** UNKNOWN when the interview didn't cover it: an experience rule must not rule out on a guess. */
    public enum Experience { NONE, SOME, EXPERIENCED, UNKNOWN }

    /**
     * What the animal profile asks of the adopter's experience. REQUIRED and PREFERRED are kept
     * apart because only a requirement rules a pair out; a preference becomes a question.
     */
    public enum ExperienceNeed { REQUIRED, PREFERRED, NOT_NEEDED, UNKNOWN }

    /** Where a dealbreaker came from: a deterministic rule or the LLM's judgment. */
    public enum Source { RULE, LLM }

    // --- Phase 2: review ---

    /** Issue types the Reviewer can report. The type decides where the issue is routed. */
    public enum IssueType {
        HALLUCINATION,              // the justification states something that is in neither the profiles nor the sources
        IGNORED_INCOMPATIBILITY,    // a relevant restriction was ignored
        SCORE_INCONSISTENT,         // the score doesn't match the text or the rubric
        UNKNOWN_TREATED_AS_FACT,    // an UNKNOWN field was treated as yes or no
        BIAS,                       // judgment based on criteria unrelated to the animal's welfare
        EXTRACTION_ERROR            // a profile contradicts its source: not the Matcher's fault
    }

    public enum Severity { LOW, HIGH }

    public enum ReviewStatus {
        NOT_REVIEWED,               // ruled out by a rule, so there was no assessment to review
        APPROVED,                   // approved on the first assessment
        APPROVED_AFTER_REVISION,    // the Matcher fixed it and the Reviewer approved
        UNRESOLVED                  // out of attempts: needs human attention
    }

    // --- Phase 2: interview ---

    /** Topics the interview must cover to build a complete AdopterProfile. */
    public enum InterviewTopic {
        HOUSING, LANDLORD, HOURS_ALONE, ACTIVITY, KIDS, CURRENT_PETS, EXPERIENCE, WANTED_SPECIES, EXPECTATIONS
    }
}
