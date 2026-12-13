package org.petadoption.agent;

import org.junit.jupiter.api.Test;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.ollama.api.ThinkOption;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;

class AgentSettingsTest {

    @Test
    void nothingConfiguredMeansProviderDefaults() {
        assertThat(new AgentSettings(new MockEnvironment()).optionsFor("matcher")).isNull();
    }

    @Test
    void thinkFalseDisablesReasoningOnOllama() {
        var environment = new MockEnvironment()
                .withProperty("spring.ai.ollama.chat.options.model", "qwen3.8")
                .withProperty("petadoption.agents.extractor.think", "false");
        var options = new AgentSettings(environment).optionsFor("extractor");
        assertThat(options).isInstanceOf(OllamaChatOptions.class);
        assertThat(((OllamaChatOptions) options).getThinkOption()).isEqualTo(ThinkOption.ThinkBoolean.DISABLED);
        // Regression: the Ollama builder defaults to "mistral", which would silently replace
        // the configured model just because reasoning was turned off.
        assertThat(options.getModel()).isEqualTo("qwen3.8");
    }

    @Test
    void modelAndThinkTogether() {
        var environment = new MockEnvironment()
                .withProperty("petadoption.agents.reviewer.model", "qwen3.8")
                .withProperty("petadoption.agents.reviewer.think", "true");
        var options = (OllamaChatOptions) new AgentSettings(environment).optionsFor("reviewer");
        assertThat(options.getModel()).isEqualTo("qwen3.8");
        assertThat(options.getThinkOption()).isEqualTo(ThinkOption.ThinkBoolean.ENABLED);
    }

    @Test
    void thinkIsIgnoredWithAnotherProvider() {
        var environment = new MockEnvironment()
                .withProperty("spring.ai.model.chat", "anthropic")
                .withProperty("petadoption.agents.extractor.think", "false");
        assertThat(new AgentSettings(environment).optionsFor("extractor")).isNull();
    }
}
