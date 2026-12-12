package org.petadoption.guardrail;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PiiRedactorTest {

    private final PiiRedactor redactor = new PiiRedactor();

    @Test
    void removesEmailPhonePostalCodeAndAddress() {
        var result = redactor.redact("Moro no 123 rue King Ouest, Sherbrooke J1H 4A5. "
                + "Liga no (819) 555-1234 ou marc.test@example.com");
        assertThat(result.text())
                .doesNotContain("123 rue King", "J1H 4A5", "555-1234", "marc.test@example.com")
                .contains("[ADDRESS REMOVIDO]", "[POSTAL_CODE REMOVIDO]", "[PHONE REMOVIDO]", "[EMAIL REMOVIDO]");
        assertThat(result.found()).containsExactlyInAnyOrder("EMAIL", "PHONE", "POSTAL_CODE", "ADDRESS");
    }

    @Test
    void keepsTheNumbersThatMatterForMatching() {
        // A false positive would be serious: we would lose profile information.
        var text = "Fico 4 horas fora, tenho 2 cães, minha filha tem 12 anos e moro num 4½ desde 2019.";
        var result = redactor.redact(text);
        assertThat(result.changed()).isFalse();
        assertThat(result.text()).isEqualTo(text);
    }
}
