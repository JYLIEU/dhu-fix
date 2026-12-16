package com.dhu.fix.modules.sla.task;

import com.dhu.fix.modules.sla.service.SlaEventService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

/**
 * SLA 两阶段扫描定时任务（每分钟触发）。
 */
@Component
public class SlaScanTask {

    private static final Logger log = LoggerFactory.getLogger(SlaScanTask.class);
    private final SlaEventService slaEventService;
    private final Clock clock;

    public SlaScanTask(SlaEventService slaEventService, Clock clock) {
        this.slaEventService = slaEventService;
        this.clock = clock;
    }

    @Scheduled(cron = "${dhu-fix.m4.sla.scan-cron:0 * * * * ?}")
    public void scan() {
        Instant now = clock.instant();
        slaEventService.scanAcceptTimeouts(now);
        slaEventService.scanRepairTimeouts(now);
        slaEventService.scanToAssignReminders(now);
        slaEventService.scanToAcceptReminders(now);
        slaEventService.processDueEvents(now);
        log.info("SLA scheduled scan tick completed: tickUtc={}", now);
    }
}
