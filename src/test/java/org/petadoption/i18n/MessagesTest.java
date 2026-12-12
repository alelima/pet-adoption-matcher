package org.petadoption.i18n;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MessagesTest {

    @Test
    void frenchCanadaIsTheLanguageNameGivenToThePrompts() {
        assertThat(Messages.forTag("fr-CA").languageName()).isEqualTo("French (Canada)");
    }

    @Test
    void frenchMessagesKeepApostrophesAndPlaceholders() {
        // An apostrophe would be swallowed by MessageFormat; String.format keeps it.
        assertThat(Messages.forTag("fr-CA").get("dealbreaker.tooManyHoursAlone", 6, 10))
                .isEqualTo("Maximum 6 h seul ; serait seul 10 h");
        assertThat(Messages.forTag("fr").get("dealbreaker.landlordForbidsPets"))
                .isEqualTo("Le propriétaire n'accepte pas les animaux");
    }

    @Test
    void englishDoesNotFallBackToTheJvmLocale() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.CANADA_FRENCH);   // like the developer's machine
            assertThat(Messages.forTag("en").get("dealbreaker.landlordForbidsPets"))
                    .isEqualTo("The landlord does not allow pets");
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void everyKeyExistsInBothLanguages() throws IOException {
        // Read the files themselves: a ResourceBundle's keySet() includes keys inherited from the
        // base file, so a key missing in French would go unnoticed.
        assertThat(keys("messages_fr.properties")).isEqualTo(keys("messages.properties"));
    }

    private static Set<Object> keys(String file) throws IOException {
        var properties = new Properties();
        try (var input = MessagesTest.class.getResourceAsStream("/i18n/" + file)) {
            properties.load(new InputStreamReader(input, StandardCharsets.UTF_8));
        }
        return properties.keySet();
    }
}
