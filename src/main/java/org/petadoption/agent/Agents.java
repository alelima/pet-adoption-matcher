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
     * Each agent can use a different model and reasoning setting (see AgentSettings).
     * Conversational agents need speed; judgment agents need quality: there is no reason for
     * them to share a configuration.
     */
    static ChatClient client(ChatClient.Builder builder, ChatOptions options) {
        if (options == null) return builder.build();
        return builder.defaultOptions(options.mutate()).build();
    }

    static String prompt(Resource resource, String language) throws IOException {
        return resource.getContentAsString(StandardCharsets.UTF_8).replace("{language}", language);
    }
}
