package br.gov.quixada.sports.match;

import br.gov.quixada.sports.category.Category;
import br.gov.quixada.sports.competition.Competition;
import br.gov.quixada.sports.registration.TeamRegistration;
import br.gov.quixada.sports.stage.Stage;
import br.gov.quixada.sports.stage.StageGroup;
import br.gov.quixada.sports.stage.StageType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
@Builder
@Entity
@Table(name = "db_match")
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Match {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    @Setter(AccessLevel.PRIVATE)
    private Long id;

    @Column(nullable = false)
    private Integer round;

    @Column
    private LocalDateTime scheduledAt;

    @Column(length = 150)
    private String venue;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MatchStatus status;

    private Integer homeGoals;

    private Integer awayGoals;

    /** Free-form text: ad hoc communication, not tied to status. */
    @Column(length = 500)
    private String notes;

    /** Informational: set only on the transition to CANCELED. */
    private LocalDateTime canceledAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "home_registration_id")
    private TeamRegistration homeRegistration;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "away_registration_id")
    private TeamRegistration awayRegistration;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stage_id")
    private Stage stage;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "group_id")
    private StageGroup group;

    private Integer bracketPosition;

    @Column(name = "is_third_place", nullable = false)
    @Builder.Default
    private boolean thirdPlace = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "next_match_id")
    private Match nextMatch;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private BracketSlot nextMatchSlot;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "loser_next_match_id")
    private Match loserNextMatch;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private BracketSlot loserNextMatchSlot;

    private Integer homePenaltyGoals;

    private Integer awayPenaltyGoals;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "winner_registration_id")
    private TeamRegistration winnerRegistration;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private MatchResolutionType resolutionType;

    public void setRegistrations(TeamRegistration home, TeamRegistration away) {
        this.homeRegistration = home;
        this.awayRegistration = away;
    }

    public void assignSlot(BracketSlot slot, TeamRegistration registration) {
        if (slot == BracketSlot.HOME) {
            this.homeRegistration = registration;
        } else if (slot == BracketSlot.AWAY) {
            this.awayRegistration = registration;
        }
    }

    public void updateDetails(Integer round, LocalDateTime scheduledAt, String venue,
                              TeamRegistration home, TeamRegistration away) {
        this.round = round;
        this.scheduledAt = scheduledAt;
        this.venue = venue;
        this.homeRegistration = home;
        this.awayRegistration = away;
    }

    public void updateScheduleDetails(LocalDateTime scheduledAt, String venue) {
        this.scheduledAt = scheduledAt;
        this.venue = venue;
    }

    public void changeStatus(MatchStatus newStatus, LocalDateTime now) {
        if (this.status == newStatus) {
            return;
        }
        this.status = newStatus;
        if (newStatus == MatchStatus.CANCELED) {
            this.canceledAt = now;
        }
    }

    /**
     * Free-form field: can be set, changed, or cleared in any status.
     * Blank text is normalized to null.
     */
    public void updateNotes(String notes) {
        this.notes = normalizeNotes(notes);
    }

    private static String normalizeNotes(String notes) {
        return (notes == null || notes.isBlank()) ? null : notes.trim();
    }

    public void recordResult(Integer homeGoals, Integer awayGoals) {
        TeamRegistration winner = null;
        if (homeGoals != null && awayGoals != null) {
            if (homeGoals > awayGoals) {
                winner = this.homeRegistration;
            } else if (awayGoals > homeGoals) {
                winner = this.awayRegistration;
            }
        }
        recordResult(homeGoals, awayGoals, null, null, winner, MatchResolutionType.REGULAR_TIME);
    }

    public void recordResult(Integer homeGoals,
                             Integer awayGoals,
                             Integer homePenaltyGoals,
                             Integer awayPenaltyGoals,
                             TeamRegistration winner,
                             MatchResolutionType resolutionType) {
        this.homeGoals = homeGoals;
        this.awayGoals = awayGoals;
        this.homePenaltyGoals = homePenaltyGoals;
        this.awayPenaltyGoals = awayPenaltyGoals;
        this.winnerRegistration = winner;
        this.resolutionType = resolutionType;
        this.status = MatchStatus.COMPLETED;
    }

    public void applyAdministrativeDecision(Integer homeGoals,
                                            Integer awayGoals,
                                            Integer homePenaltyGoals,
                                            Integer awayPenaltyGoals,
                                            TeamRegistration winner,
                                            String notes) {
        this.homeGoals = homeGoals;
        this.awayGoals = awayGoals;
        this.homePenaltyGoals = homePenaltyGoals;
        this.awayPenaltyGoals = awayPenaltyGoals;
        this.winnerRegistration = winner;
        this.resolutionType = MatchResolutionType.ADMINISTRATIVE_DECISION;
        this.notes = normalizeNotes(notes);
        this.status = MatchStatus.COMPLETED;
    }

    public boolean isKnockout() {
        return this.stage != null && this.stage.getType() == StageType.KNOCKOUT;
    }

    public Category resolveCategory() {
        if (this.stage != null && this.stage.getCategory() != null) {
            return this.stage.getCategory();
        }
        if (this.homeRegistration != null && this.homeRegistration.getCategory() != null) {
            return this.homeRegistration.getCategory();
        }
        if (this.awayRegistration != null) {
            return this.awayRegistration.getCategory();
        }
        return null;
    }

    public Competition resolveCompetition() {
        Category category = resolveCategory();
        if (category != null && category.getCompetition() != null) {
            return category.getCompetition();
        }
        if (this.homeRegistration != null && this.homeRegistration.getCompetition() != null) {
            return this.homeRegistration.getCompetition();
        }
        if (this.awayRegistration != null) {
            return this.awayRegistration.getCompetition();
        }
        return null;
    }

    @PrePersist
    private void prePersist() {
        if (this.status == null) {
            this.status = MatchStatus.SCHEDULED;
        }
        this.notes = normalizeNotes(this.notes);
    }
}
