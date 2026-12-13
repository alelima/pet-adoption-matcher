package org.petadoption.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Per-agent model settings, read from petadoption.agents.<name>.*:
 * - model: empty = the provider's default model;
 * - think: true / false / empty (= the model's default; qwen3 thinks by default).
 *
 * Why per agent: reasoning tokens are most of the output cost. qwen3 spent 292 tokens and
 * ~30 s "thinking" to answer one word that it gives in 1 token without thinking. An agent
 * that copies facts into a schema may not need that; one that judges the others' work may.
 *
 * "think" is an Ollama option. With another provider it is ignored, with a warning, rather
 * than sending Ollama options to a model that doesn't know them.
 */
@Component
public class AgentSettings {

    private static final Logger log = LoggerFactory.getLogger(AgentSettings.class);

    private final Environment environment;
    private final boolean ollama;

    public AgentSettings(Environment environment) {
        this.environment = environment;
        this.ollama = "ollama".equals(environment.getProperty("spring.ai.model.chat", "ollama"));
    }

    /** The default options for one agent, or null when nothing is configured for it. */
    ChatOptions optionsFor(String agent) {
        String model = environment.getProperty("petadoption.agents." + agent + ".model", "").trim();
        String think = environment.getProperty("petadoption.agents." + agent + ".think", "").trim();

        if (!think.isEmpty() && !ollama) {
            log.warn("[{}] think={} ignored: it is an Ollama option", agent, think);
            think = "";
        }
        if (model.isEmpty() && think.isEmpty()) return null;

        if (think.isEmpty()) {
            return ChatOptions.builder().model(model).build();
        }
        // OllamaChatOptions.builder() fills in "mistral" when no model is given, and these
        // options override the configured default. Name the default model explicitly, or
        // turning reasoning off would silently switch models.
        String effectiveModel = model.isEmpty()
                ? environment.getProperty("spring.ai.ollama.chat.options.model", "")
                : model;
        var options = OllamaChatOptions.builder();
        if (!effectiveModel.isEmpty()) options.model(effectiveModel);
        if (Boolean.parseBoolean(think)) options.enableThinking(); else options.disableThinking();
        log.info("[{}] model={} think={}", agent, effectiveModel, think);
        return options.build();
    }
}
