package org.petadoption.interview;

/**
 * Whoever answers the interview: a person in the terminal or an LLM role-playing a persona.
 * The session can't tell the difference: same idea as swapping Ollama for a fake server.
 */
@FunctionalInterface
public interface Respondent {
    /** @return the answer, or null if the person ended the conversation. */
    String answer(String question);
}
