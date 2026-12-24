package za.co.tms.scheduler;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.tms.service.PlannedMoveService;

import java.time.LocalDate;

/**
 * Applies planned moves on their effective date. Runs at 00:05 so a move dated D is in place for the
 * whole of D, before the 06:00 advertising refresh. Also runs once on start-up so moves are not
 * missed when the server was down at 00:05.
 */
@Slf4j
@Component
@AllArgsConstructor
public class PlannedMoveScheduler {

    private final PlannedMoveService plannedMoveService;

    @Scheduled(cron = "0 5 0 * * *")
    public void applyDueMoves() {
        plannedMoveService.applyDueMoves(LocalDate.now());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void applyOnStartup() {
        try {
            plannedMoveService.applyDueMoves(LocalDate.now());
        } catch (Exception e) {
            log.error("Applying planned moves on start-up failed: {}", e.getMessage(), e);
        }
    }
}