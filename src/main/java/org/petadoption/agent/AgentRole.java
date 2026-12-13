package org.petadoption.agent;

/**
 * The roles an LLM plays in the pipeline. Each role has its own configuration block
 * (petadoption.agents.<role>, with the YAML key in kebab-case: ADOPTER_EXTRACTOR →
 * adopter-extractor) and its own name in the telemetry.
 */
public enum AgentRole {
    EXTRACTOR,
    ADOPTER_EXTRACTOR,
    INTERVIEWER,
    MATCHER,
    REVIEWER,
    PERSONA;

    /** The kebab-case name used in YAML and in logs. */
    public String key() {
        return name().toLowerCase().replace('_', '-');
    }
}
