package com.dhu.fix.modules.sla.service;

import java.time.Instant;

public interface SlaEventService {

    void scanAcceptTimeouts(Instant now);

    void scanRepairTimeouts(Instant now);

    void scanToAssignReminders(Instant now);

    void scanToAcceptReminders(Instant now);

    void processDueEvents(Instant now);
}
