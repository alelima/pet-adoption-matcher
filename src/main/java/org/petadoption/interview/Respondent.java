package org.petadoption.interview;

/**
 * Quem responde à entrevista. Pode ser uma pessoa no terminal ou um LLM simulando uma persona.
 * A sessão não sabe a diferença: é a mesma ideia de trocar o Ollama pelo servidor falso.
 */
@FunctionalInterface
public interface Respondent {
    /** @return a resposta, ou null se a pessoa encerrou a conversa. */
    String answer(String question);
}
