package com.erstorage.erstorageapi.trash;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every hour, deletes for good what has been in the trash longer than the retention (30 days). */
@Component
public class TrashCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(TrashCleanupJob.class);

    private final TrashService trashService;

    public TrashCleanupJob(TrashService trashService) {
        this.trashService = trashService;
    }

    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
    public void run() {
        try {
            int deleted = trashService.purgeExpired();
            if (deleted > 0) {
                log.info("Deleted {} items that had been in the trash too long", deleted);
            }
        } catch (RuntimeException exception) {
            log.warn("Could not empty old items from the trash", exception);
        }
    }
}
