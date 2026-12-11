package org.petadoption.domain;

import org.petadoption.domain.Enums.IssueType;
import org.petadoption.domain.Enums.Severity;

public record ReviewIssue(IssueType type, Severity severity, String detail) {}
