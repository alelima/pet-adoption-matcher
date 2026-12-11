package org.petadoption.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.petadoption.domain.Enums.LimitStatus;

/**
 * Um limite numérico com estado explícito.
 *
 * {@code value} só tem significado quando {@code status == LIMITED}. Nos outros estados
 * ele é ignorado (e normalizado para 0). Assim o schema pode exigir um inteiro, como a
 * saída estruturada nativa exige, sem que o modelo seja forçado a "inventar" um limite:
 * o "não sei" fica no enum, onde é uma resposta legítima.
 */
public record Limit(LimitStatus status, int value) {

    public static final Limit UNKNOWN = new Limit(LimitStatus.UNKNOWN, 0);
    public static final Limit UNLIMITED = new Limit(LimitStatus.UNLIMITED, 0);

    public static Limit of(int value) {
        return new Limit(LimitStatus.LIMITED, value);
    }

    @JsonIgnore   // sem isso o Jackson vê um getter "isX" e grava um campo extra "limited" no contrato
    public boolean isLimited() {
        return status == LimitStatus.LIMITED;
    }

    /**
     * Valor efetivo para uma restrição de MÁXIMO (ex.: horas sozinho).
     * Sem limite = +∞, o elemento neutro: nunca elimina. UNKNOWN também não elimina,
     * mas quem chama deve transformá-lo em pergunta ao abrigo.
     */
    public int asMaximum() {
        return isLimited() ? value : Integer.MAX_VALUE;
    }

    /** Valor efetivo para uma restrição de MÍNIMO (ex.: idade das crianças). Sem limite = 0. */
    public int asMinimum() {
        return isLimited() ? value : 0;
    }
}
