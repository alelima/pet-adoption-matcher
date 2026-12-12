package org.petadoption.guardrail;

import org.petadoption.domain.Age;
import org.petadoption.domain.Evidence;
import org.petadoption.domain.Enums.LimitStatus;
import org.petadoption.domain.Limit;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Checks that a profile's evidence agrees with its own values. Complements EvidenceVerifier,
 * which compares quotes with the SOURCE; this one compares quotes with the PROFILE.
 *
 * 1. Every evidence item must name a real field. "cats" or "dogs" can't be checked by code.
 * 2. A field backed by a valid quote but left UNKNOWN is suspicious: the model found the
 *    information and then didn't use it (Minou's goodWithCats had a quote and was UNKNOWN).
 *
 * Like the other guardrails, it doesn't fix anything: it returns the problems.
 */
public final class EvidenceCoherence {

    private EvidenceCoherence() {}

    public static List<String> check(Record profile, List<Evidence> evidence) {
        if (evidence == null) return List.of();
        Map<String, RecordComponent> fields = Arrays.stream(profile.getClass().getRecordComponents())
                .collect(Collectors.toMap(RecordComponent::getName, Function.identity()));
        List<String> problems = new ArrayList<>();
        for (String field : evidence.stream().map(Evidence::field).distinct().toList()) {
            RecordComponent component = fields.get(field);
            if (component == null) {
                problems.add("evidence names an unknown field: \"" + field + "\"");
            } else if (isUnknown(read(component, profile))) {
                problems.add("field " + field + " has a quote but was left UNKNOWN");
            }
        }
        return problems;
    }

    private static boolean isUnknown(Object value) {
        return switch (value) {
            case Enum<?> enumValue -> enumValue.name().equals("UNKNOWN");
            case Limit limit -> limit.status() == LimitStatus.UNKNOWN;
            case Age age -> !age.isKnown();
            case null, default -> false;
        };
    }

    private static Object read(RecordComponent component, Record profile) {
        try {
            return component.getAccessor().invoke(profile);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
