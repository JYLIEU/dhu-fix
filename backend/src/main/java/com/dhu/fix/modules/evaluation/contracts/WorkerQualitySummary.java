package com.dhu.fix.modules.evaluation.contracts;

import java.util.OptionalInt;

public record WorkerQualitySummary(
        OptionalInt qualityScore,
        long validEvaluationCount
) {
}
