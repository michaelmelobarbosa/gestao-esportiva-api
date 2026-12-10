package br.gov.quixada.sports.stage;

import br.gov.quixada.sports.category.Category;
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
@Table(name = "db_stage")
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class Stage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    @Setter(AccessLevel.PRIVATE)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(nullable = false)
    private Integer stageOrder;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private StageType type;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private FormatPreset formatPreset;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private StageStatus status;

    @Column(name = "config_json", length = 4000)
    private String configJson;

    private LocalDateTime canceledAt;

    public void start() {
        if (this.status == StageStatus.DRAFT) {
            this.status = StageStatus.IN_PROGRESS;
        }
    }

    public void complete() {
        if (this.status != StageStatus.CANCELED) {
            this.status = StageStatus.COMPLETED;
        }
    }

    public void cancel(LocalDateTime now) {
        this.status = StageStatus.CANCELED;
        this.canceledAt = now;
    }

    public void reopenToInProgress() {
        if (this.status == StageStatus.COMPLETED || this.status == StageStatus.DRAFT) {
            this.status = StageStatus.IN_PROGRESS;
        }
    }

    @PrePersist
    private void prePersist() {
        if (this.status == null) {
            this.status = StageStatus.DRAFT;
        }
    }
}
