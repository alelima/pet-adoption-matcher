package org.petadoption.domain;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a profile field whose known value must be backed by a quote from the source.
 *
 * The criterion: the field is read by HardConstraintChecker, so its value alone can rule out an
 * adoption without a person ever reading it. A value like that has to be auditable. Fields
 * that only feed the Matcher's judgment (energy, temperament...) are checked by the Reviewer.
 *
 * UNKNOWN values are exempt: they claim nothing, so there is nothing to quote.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.RECORD_COMPONENT)
public @interface EvidenceRequired {}
