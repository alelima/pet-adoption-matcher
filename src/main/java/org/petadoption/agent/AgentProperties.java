package org.petadoption.agent;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Map;

/**
 * Typed view of petadoption.agents.*. The map is keyed by AgentRole, so a misspelled role
 * in the YAML ("extracter:") fails at startup instead of being silently ignored.
 */
@ConfigurationProperties(prefix = "petadoption")
public record AgentProperties(Map<AgentRole, Agent> agents) {

    public AgentProperties {
        agents = agents == null ? Map.of() : Map.copyOf(agents);
    }

    /**
     * @param model empty = the provider's default model
     * @param think Ollama only: true / false / null = the model's default (qwen3 thinks by default)
     */
    public record Agent(String model, Boolean think) {}

    Agent of(AgentRole role) {
        return agents.getOrDefault(role, new Agent(null, null));
    }
}
