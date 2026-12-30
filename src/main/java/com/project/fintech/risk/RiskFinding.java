package com.project.fintech.risk;

import com.project.fintech.entity.AlertSeverity;

public record RiskFinding(String ruleCode, AlertSeverity severity, String details) {
}
