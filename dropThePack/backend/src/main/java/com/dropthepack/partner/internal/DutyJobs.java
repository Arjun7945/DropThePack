package com.dropthepack.partner.internal;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Ends the duty of partners who forgot to, so "Available" always means someone who can be asked. */
@Component
class DutyJobs {

    private final PartnerService partners;

    DutyJobs(PartnerService partners) {
        this.partners = partners;
    }

    @Scheduled(fixedDelayString = "PT5M", initialDelayString = "PT40S")
    @SchedulerLock(name = "partner.idle-duty", lockAtMostFor = "PT5M")
    void endIdleDuty() {
        partners.endIdleDuty();
    }
}
