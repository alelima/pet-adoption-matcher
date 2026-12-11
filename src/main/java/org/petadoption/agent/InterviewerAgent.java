package org.petadoption.agent;

import org.petadoption.interview.Exchange;
import org.petadoption.interview.InterviewTurn;
import org.springframework.ai.chat.client.AdvisorParams;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Agente 3: conversa com o adotante e produz um AdopterProfile.
 *
 * É o primeiro agente com várias rodadas, mas continua SEM memória própria: a cada turno
 * recebe a transcrição inteira, montada pelo orquestrador. O estado da conversa é um dado
 * explícito (List<Exchange>), não um histórico escondido dentro do framework. Isso facilita
 * depurar, auditar, filtrar (o guardrail roda antes de entrar na transcrição) e testar.
 *
 * Só conduz a conversa. Extrair o perfil da transcrição é outro papel, com outro modelo
 * (AdopterExtractorAgent): conversar pede rapidez, extrair pede precisão. Aprendemos isso
 * quando o modelo pequeno transformou a cadela Luna num gato.
 */
@Component
public class InterviewerAgent {

    private final ChatClient chat;
    private final String interviewPrompt;

    public InterviewerAgent(ChatClient.Builder builder,
                            @Value("classpath:prompts/interviewer-system.st") Resource interview,
                            @Value("${petadoption.output-language}") String language,
                            @Value("${petadoption.agents.interviewer.model:}") String model) throws IOException {
        this.chat = Agents.client(builder, model);
        this.interviewPrompt = Agents.prompt(interview, language);
    }

    public InterviewTurn nextTurn(List<Exchange> transcript) {
        var response = chat.prompt()
                .system(interviewPrompt)
                .user(u -> u.text("Transcrição até agora:\n\n{t}").param("t", format(transcript)))
                .advisors(AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT)
                .call()
                .responseEntity(InterviewTurn.class);
        AgentTelemetry.log("interviewer", "turn-" + transcript.size(), response.response());
        InterviewTurn t = response.entity();
        if (t == null) throw new IllegalStateException("Entrevistador não devolveu um turno válido");
        return new InterviewTurn(t.coveredTopics() == null ? List.of() : t.coveredTopics(), t.nextQuestion());
    }


    public static String format(List<Exchange> transcript) {
        return transcript.stream()
                .map(e -> "Entrevistador: " + e.question() + "\nAdotante: " + e.answer())
                .collect(Collectors.joining("\n\n"));
    }
}
