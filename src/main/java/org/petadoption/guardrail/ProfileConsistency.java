package org.petadoption.guardrail;

import org.petadoption.domain.AnimalProfile;
import org.petadoption.domain.Enums.Compat;
import org.petadoption.domain.Enums.LimitStatus;

import java.util.ArrayList;
import java.util.List;

/**
 * Checks that an animal profile's fields agree with EACH OTHER. The evidence guardrails compare
 * the profile with its source; this one needs no source at all: some combinations are
 * contradictions whatever the profile text says.
 *
 * Found by the eval: "goodWithKids: NO" with "minKidsAge: 13". The age limit says children from
 * 13 are fine; the NO would rule out a family with a 15-year-old. Like the other guardrails, it
 * reports and fixes nothing: which of the two values is wrong is a question for the source.
 */
public final class ProfileConsistency {

    private ProfileConsistency() {}

    public static List<String> check(AnimalProfile profile) {
        List<String> problems = new ArrayList<>();
        LimitStatus minKidsAge = profile.minKidsAge() == null ? LimitStatus.UNKNOWN : profile.minKidsAge().status();
        if (minKidsAge != LimitStatus.UNKNOWN && profile.goodWithKids() != Compat.YES) {
            problems.add("minKidsAge is %s but goodWithKids is %s: an age rule for children implies YES"
                    .formatted(minKidsAge == LimitStatus.LIMITED ? "from " + profile.minKidsAge().value() : minKidsAge,
                            profile.goodWithKids()));
        }
        return problems;
    }
}
