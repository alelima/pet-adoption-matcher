package org.petadoption.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatResponse;

/**
 * Minimal Phase 1 observability: one log line per call, with model and tokens.
 * In Phase 3 this becomes Micrometer metrics and OpenTelemetry traces.
 */
final class AgentTelemetry {
    private static final Logger log = LoggerFactory.getLogger("org.petadoption.telemetry");

    private AgentTelemetry() {}

    static void log(String agent, String subject, ChatResponse response) {
        if (response == null || response.getMetadata() == null) return;
        var metadata = response.getMetadata();
        var usage = metadata.getUsage();
        log.info("agent={} subject={} model={} inputTokens={} outputTokens={}",
                agent, subject, metadata.getModel(),
                usage == null ? "?" : usage.getPromptTokens(),
                usage == null ? "?" : usage.getCompletionTokens());
    }
}
