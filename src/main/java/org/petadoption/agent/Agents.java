package org.petadoption.agent;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Utilities shared by the agents. */
final class Agents {
    private Agents() {}

    /**
     * Each agent can use a different model (petadoption.agents.<name>.model).
     * Empty = the provider's default model. Conversational agents need speed; judgment
     * agents need quality: there is no reason for them to share a model.
     */
    static ChatClient client(ChatClient.Builder builder, String model) {
        if (model == null || model.isBlank()) return builder.build();
        return builder.defaultOptions(ChatOptions.builder().model(model)).build();
    }

    static String prompt(Resource resource, String language) throws IOException {
        return resource.getContentAsString(StandardCharsets.UTF_8).replace("{language}", language);
    }
}
