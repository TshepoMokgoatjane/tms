package za.co.tms.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** A move-out or room move scheduled for a future date and applied by a daily job. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "planned_move")
public class PlannedMove {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PlannedMoveType type;

    /** Destination room. Null for MOVE_OUT. */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "target_room_id")
    private Room targetRoom;

    @Column(nullable = false)
    private LocalDate effectiveDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PlannedMoveStatus status = PlannedMoveStatus.PENDING;

    @Column(length = 500)
    private String note;

    /** Why a move is waiting, failed or was cancelled. */
    @Column(length = 500)
    private String statusMessage;

    private LocalDateTime createdAt;
    private LocalDateTime appliedAt;

    @PrePersist
    void prePersist() {
        this.createdAt = LocalDateTime.now();
    }
}