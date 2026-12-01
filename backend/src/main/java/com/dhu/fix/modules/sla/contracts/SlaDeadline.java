package com.dhu.fix.modules.sla.contracts;

import java.time.Instant;

public record SlaDeadline(
        Instant deadline,
        int ruleVersion
) {
}
