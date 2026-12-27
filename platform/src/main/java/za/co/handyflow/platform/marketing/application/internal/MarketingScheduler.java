package za.co.handyflow.platform.marketing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

import za.co.handyflow.platform.shared.SchedulerLease;

@Slf4j
@Component
@RequiredArgsConstructor
public class MarketingScheduler {

    /** Optional so a class built by hand in a test still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    private final MarketingService         marketingService;
    private final MarketingDeliveryService deliveryService;
    private final MarketingFormService     formService;

    // Batch size is marketing.send.batch-size (default 50) per run. Safe on multiple instances:
    // the queue is claimed with FOR UPDATE SKIP LOCKED, and a run already in progress on this
    // instance is skipped rather than overlapped.
    @Scheduled(cron = "0 */2 * * * *", zone = "Africa/Johannesburg")
    void processSendQueue() {
        SchedulerLease.run(lease, "marketing.MarketingScheduler.processSendQueue", Duration.ofMinutes(10), this::processSendQueueNow);
    }

    void processSendQueueNow() {
        deliveryService.processQueue();   // never throws; logs its own failures
    }

    // Unconfirmed double-opt-in requests are personal data with no purpose once the link has expired: purge after a 30-day grace.
    @Scheduled(cron = "0 30 2 * * *", zone = "Africa/Johannesburg")
    void purgeExpiredOptInRequests() {
        SchedulerLease.run(lease, "marketing.MarketingScheduler.purgeExpiredOptInRequests", Duration.ofMinutes(60), this::purgeExpiredOptInRequestsNow);
    }

    void purgeExpiredOptInRequestsNow() {
        try {
            int n = formService.purgeExpiredOptInRequests(30);
            if (n > 0) log.info("MarketingScheduler: purged {} expired unconfirmed opt-in request(s)", n);
        } catch (Exception e) {
            log.error("MarketingScheduler: opt-in purge failed", e);
        }
    }

    // Each due campaign launches in its own transaction (via the service proxy), so one
    // failing campaign can't roll back or block the others.
    @Scheduled(cron = "0 */5 * * * *", zone = "Africa/Johannesburg")
    void launchScheduledCampaigns() {
        SchedulerLease.run(lease, "marketing.MarketingScheduler.launchScheduledCampaigns", Duration.ofMinutes(10), this::launchScheduledCampaignsNow);
    }

    void launchScheduledCampaignsNow() {
        try {
            for (MarketingService.DueCampaign due : marketingService.findDueScheduledCampaigns()) {
                try {
                    marketingService.launchDueCampaign(due);
                } catch (Exception e) {
                    log.error("MarketingScheduler: failed to launch scheduled campaign={}", due.campaignId(), e);
                }
            }
        } catch (Exception e) {
            log.error("MarketingScheduler: scheduled-campaign sweep failed", e);
        }
    }
}