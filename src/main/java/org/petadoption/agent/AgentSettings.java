package org.petadoption.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Builds each agent's default chat options from its AgentProperties block.
 *
 * Why per agent: reasoning tokens are most of the output cost. qwen3 spent 292 tokens and
 * ~30 s "thinking" to answer one word that it gives in 1 token without thinking. An agent
 * that judges the others' work may not need that; one whose quotes the guardrails check does.
 *
 * "think" is an Ollama option. With another provider it is ignored, with a warning, rather
 * than sending Ollama options to a model that doesn't know them.
 */
@Component
@EnableConfigurationProperties(AgentProperties.class)
public class AgentSettings {

    private static final Logger log = LoggerFactory.getLogger(AgentSettings.class);

    private final AgentProperties properties;
    private final boolean ollama;
    private final String defaultOllamaModel;

    public AgentSettings(AgentProperties properties,
                         @Value("${spring.ai.model.chat:ollama}") String chatProvider,
                         @Value("${spring.ai.ollama.chat.options.model:}") String defaultOllamaModel) {
        this.properties = properties;
        this.ollama = "ollama".equals(chatProvider);
        this.defaultOllamaModel = defaultOllamaModel;
    }

    /** The default options for one agent, or null when nothing is configured for it. */
    ChatOptions optionsFor(AgentRole role) {
        var agent = properties.of(role);
        String model = agent.model() == null ? "" : agent.model().trim();
        Boolean think = agent.think();

        if (think != null && !ollama) {
            log.warn("[{}] think={} ignored: it is an Ollama option", role.key(), think);
            think = null;
        }
        if (model.isEmpty() && think == null) return null;

        if (think == null) {
            return ChatOptions.builder().model(model).build();
        }
        // OllamaChatOptions.builder() fills in "mistral" when no model is given, and these
        // options override the configured default. Name the default model explicitly, or
        // turning reasoning off would silently switch models.
        String effectiveModel = model.isEmpty() ? defaultOllamaModel : model;
        var options = OllamaChatOptions.builder();
        if (!effectiveModel.isEmpty()) options.model(effectiveModel);
        if (think) options.enableThinking(); else options.disableThinking();
        log.info("[{}] model={} think={}", role.key(), effectiveModel, think);
        return options.build();
    }
}
