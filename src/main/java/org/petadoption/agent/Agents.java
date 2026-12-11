package org.petadoption.agent;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Utilidades comuns aos agentes. */
final class Agents {
    private Agents() {}

    /**
     * Cada agente pode usar um modelo diferente (petadoption.agents.<nome>.model).
     * Vazio = o modelo padrão do provedor. Agentes de conversa precisam de rapidez;
     * agentes de julgamento, de qualidade: não há motivo para usarem o mesmo modelo.
     */
    static ChatClient client(ChatClient.Builder builder, String model) {
        if (model == null || model.isBlank()) return builder.build();
        return builder.defaultOptions(ChatOptions.builder().model(model)).build();
    }

    static String prompt(Resource r, String language) throws IOException {
        return r.getContentAsString(StandardCharsets.UTF_8).replace("{language}", language);
    }
}
