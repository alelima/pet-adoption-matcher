package org.petadoption.i18n;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.ResourceBundle;

/**
 * The output language, in one place. One setting (petadoption.output-locale) drives both:
 * - the language agents write in: {@link #languageName()} fills {language} in the prompts;
 * - the text the code itself writes (dealbreakers, open questions, flags, the interview
 *   opening), from i18n/messages*.properties.
 * Two separate settings could drift apart, e.g. French justifications next to English questions.
 *
 * Instructions to the LLM stay in English whatever this is set to: it's what small models
 * follow best, and it costs fewer tokens.
 */
@Component
public class Messages {

    // Without this control, a missing bundle falls back to the JVM's default locale, not to the
    // base file: asking for "en" on a French machine would silently return French.
    private static final ResourceBundle.Control NO_JVM_FALLBACK =
            ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES);

    private final Locale locale;
    private final ResourceBundle bundle;

    public Messages(@Value("${petadoption.output-locale:fr-CA}") String languageTag) {
        this.locale = Locale.forLanguageTag(languageTag);
        this.bundle = ResourceBundle.getBundle("i18n.messages", locale, NO_JVM_FALLBACK);
    }

    public static Messages forTag(String languageTag) {
        return new Messages(languageTag);
    }

    /** E.g. "French (Canada)": how the prompts tell the model which language to write in. */
    public String languageName() {
        return locale.getDisplayName(Locale.ENGLISH);
    }

    /**
     * String.format placeholders (%s, %d), not MessageFormat: in MessageFormat an apostrophe
     * is an escape character, and French is full of them ("l'adoptant").
     */
    public String get(String key, Object... args) {
        return String.format(locale, bundle.getString(key), args);
    }
}
