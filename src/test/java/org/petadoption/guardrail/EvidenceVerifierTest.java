package org.petadoption.guardrail;

import org.petadoption.domain.Evidence;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class EvidenceVerifierTest {

    private final EvidenceVerifier verifier = new EvidenceVerifier();

    private static final String TRANSCRIPT = """
            Entrevistador: Você já tem algum animal em casa?
            Adotante: Sim, eu tenho uma cadela chamada Luna, ela é uma labradora de 6 anos.
            Entrevistador: Que espécie procura?
            Adotante: Eu estou procurando adotar um cão, sim.""";

    @Test
    void quoteMatchesIgnoringCaseAndPunctuation() {
        var r = verifier.verify(List.of(new Evidence("currentPets", "TENHO UMA CADELA chamada Luna")),
                TRANSCRIPT, Set.of("currentPets"));
        assertThat(r.valid()).hasSize(1);
        assertThat(r.problems()).isEmpty();
    }

    @Test
    void fabricatedQuoteIsRemovedAndReported() {
        var r = verifier.verify(List.of(new Evidence("currentPets", "tenho uma gata chamada Luna")),
                TRANSCRIPT, Set.of());
        assertThat(r.valid()).isEmpty();
        assertThat(r.problems()).singleElement().asString().contains("não encontrada");
    }

    @Test
    void criticalFieldWithoutEvidenceIsReported() {
        var r = verifier.verify(List.of(new Evidence("currentPets", "tenho uma cadela chamada Luna")),
                TRANSCRIPT, Set.of("currentPets", "wantedSpecies"));
        assertThat(r.problems()).containsExactly("campo crítico sem evidência na fonte: wantedSpecies");
    }

    /**
     * O LIMITE deste guardrail, documentado como teste: ele prova que a citação EXISTE, não que o
     * VALOR decorre dela. "species: CAT" apoiado em "tenho uma cadela" passa aqui. Pegar essa
     * contradição exige entender o texto: é o trabalho do Revisor, não de um verificador.
     */
    @Test
    void doesNotCatchAWrongValueBackedByARealQuote() {
        var r = verifier.verify(List.of(new Evidence("currentPets", "tenho uma cadela chamada Luna")),
                TRANSCRIPT, Set.of("currentPets"));
        assertThat(r.problems()).isEmpty();
    }
}
