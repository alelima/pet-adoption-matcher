package org.petadoption.domain;

import java.util.List;

/**
 * Reviewer output. Note there is no "approved/rejected" field: the Reviewer only OBSERVES
 * and reports issues. The code (ReviewLoop) DECIDES whether the work goes back to the Matcher.
 */
public record Review(List<ReviewIssue> issues, String feedbackForMatcher) {}
