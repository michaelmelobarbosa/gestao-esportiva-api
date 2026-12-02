package br.gov.quixada.sports.competition;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@Component
@RequiredArgsConstructor
public class CompetitionStatusScheduler {

    private static final List<CompetitionStatus> TERMINAL_STATUSES =
            List.of(CompetitionStatus.COMPLETED, CompetitionStatus.CANCELED);

    private final CompetitionRepository repository;
    private final Clock clock;

    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "0 0 * * * *", zone = "America/Fortaleza")
    @Transactional
    public void syncStatuses() {
        var today = LocalDate.now(clock);
        repository.findByStatusNotIn(TERMINAL_STATUSES)
                .forEach(competition -> competition.syncStatus(today));
    }
}
