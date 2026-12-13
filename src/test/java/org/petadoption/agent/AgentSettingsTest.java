package org.petadoption.agent;

import org.junit.jupiter.api.Test;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.ollama.api.ThinkOption;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AgentSettingsTest {

    private static AgentSettings ollamaSettings(Map<AgentRole, AgentProperties.Agent> agents) {
        return new AgentSettings(new AgentProperties(agents), "ollama", "qwen3.8");
    }

    @Test
    void nothingConfiguredMeansProviderDefaults() {
        assertThat(ollamaSettings(Map.of()).optionsFor(AgentRole.MATCHER)).isNull();
    }

    @Test
    void thinkFalseDisablesReasoningAndKeepsTheDefaultModel() {
        var settings = ollamaSettings(Map.of(AgentRole.EXTRACTOR, new AgentProperties.Agent(null, false)));
        var options = (OllamaChatOptions) settings.optionsFor(AgentRole.EXTRACTOR);
        assertThat(options.getThinkOption()).isEqualTo(ThinkOption.ThinkBoolean.DISABLED);
        // Regression: the Ollama builder defaults to "mistral", which would silently replace
        // the configured model just because reasoning was turned off.
        assertThat(options.getModel()).isEqualTo("qwen3.8");
    }

    @Test
    void modelAndThinkTogether() {
        var settings = ollamaSettings(Map.of(AgentRole.REVIEWER, new AgentProperties.Agent("qwen3:14b", true)));
        var options = (OllamaChatOptions) settings.optionsFor(AgentRole.REVIEWER);
        assertThat(options.getModel()).isEqualTo("qwen3:14b");
        assertThat(options.getThinkOption()).isEqualTo(ThinkOption.ThinkBoolean.ENABLED);
    }

    @Test
    void thinkIsIgnoredWithAnotherProvider() {
        var properties = new AgentProperties(Map.of(AgentRole.EXTRACTOR, new AgentProperties.Agent(null, false)));
        var settings = new AgentSettings(properties, "anthropic", "");
        assertThat(settings.optionsFor(AgentRole.EXTRACTOR)).isNull();
    }

    @Test
    void yamlKeysBindToRoles() {
        var source = new MapConfigurationPropertySource(Map.of(
                "petadoption.agents.adopter-extractor.think", "false",
                "petadoption.agents.interviewer.model", "llama3.1:8b",
                "petadoption.output-locale", "fr-CA"));   // other petadoption.* keys are not ours
        var properties = new Binder(source).bind("petadoption", AgentProperties.class).get();
        assertThat(properties.of(AgentRole.ADOPTER_EXTRACTOR).think()).isFalse();
        assertThat(properties.of(AgentRole.INTERVIEWER).model()).isEqualTo("llama3.1:8b");
        assertThat(properties.of(AgentRole.MATCHER)).isEqualTo(new AgentProperties.Agent(null, null));
    }

    @Test
    void aMisspelledRoleFailsInsteadOfBeingIgnored() {
        var source = new MapConfigurationPropertySource(Map.of("petadoption.agents.extracter.think", "false"));
        assertThatThrownBy(() -> new Binder(source).bind("petadoption", AgentProperties.class))
                .isInstanceOf(BindException.class);
    }

    @Test
    void roleKeysMatchTheYaml() {
        assertThat(AgentRole.ADOPTER_EXTRACTOR.key()).isEqualTo("adopter-extractor");
        assertThat(AgentRole.REVIEWER.key()).isEqualTo("reviewer");
    }
}
