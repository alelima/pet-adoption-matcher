package org.petadoption.domain;

/**
 * Enums compartilhados pelos perfis. Ficam juntos para facilitar a leitura
 * no estudo; num projeto maior cada um iria para seu próprio arquivo.
 */
public final class Enums {
    private Enums() {}

    public enum Species { DOG, CAT, RABBIT, OTHER }

    public enum AgeGroup { BABY, YOUNG, ADULT, SENIOR, UNKNOWN }

    public enum Size { SMALL, MEDIUM, LARGE, UNKNOWN }

    public enum EnergyLevel { LOW, MEDIUM, HIGH, UNKNOWN }

    /** Três estados de propósito: ausência de informação NÃO é compatibilidade. */
    public enum Compat { YES, NO, UNKNOWN }

    /**
     * Estado de um limite numérico da ficha. Separa três situações que um número sozinho
     * confunde: limite afirmado, ausência de limite afirmada e silêncio da ficha.
     */
    public enum LimitStatus { LIMITED, UNLIMITED, UNKNOWN }

    public enum Housing { HOUSE, APARTMENT, CONDO }

    public enum Experience { NONE, SOME, EXPERIENCED }

    /** De onde veio uma eliminatória: regra determinística ou julgamento do LLM. */
    public enum Source { RULE, LLM }

    // --- Fase 2: revisão ---

    /** Tipos de problema que o Revisor pode apontar. O tipo decide para onde o problema é roteado. */
    public enum IssueType {
        HALLUCINATION,              // a justificativa afirma algo que não está nos perfis nem na ficha
        IGNORED_INCOMPATIBILITY,    // uma restrição relevante foi ignorada
        SCORE_INCONSISTENT,         // a nota não bate com o texto ou com a rubrica
        UNKNOWN_TREATED_AS_FACT,    // um campo UNKNOWN foi tratado como sim ou não
        BIAS,                       // julgamento por critério sem relação com o bem-estar do animal
        EXTRACTION_ERROR            // o perfil do animal contradiz a ficha: não é culpa do Matcher
    }

    public enum Severity { LOW, HIGH }

    public enum ReviewStatus {
        NOT_REVIEWED,               // eliminado por regra, não houve avaliação para revisar
        APPROVED,                   // aprovado na primeira avaliação
        APPROVED_AFTER_REVISION,    // o Matcher corrigiu e o Revisor aprovou
        UNRESOLVED                  // esgotou as tentativas: precisa de atenção humana
    }

    // --- Fase 2: entrevista ---

    /** Assuntos que a entrevista precisa cobrir para montar um AdopterProfile completo. */
    public enum InterviewTopic {
        HOUSING, LANDLORD, HOURS_ALONE, ACTIVITY, KIDS, CURRENT_PETS, EXPERIENCE, WANTED_SPECIES, EXPECTATIONS
    }
}
