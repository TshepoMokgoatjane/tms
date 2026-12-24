package za.co.tms.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One stay of a tenant in one room. The period is half-open: {@code startDate} is the first day in
 * the room and {@code endDate} is the day the tenant left, which is also the first day of the next
 * record. {@code endDate == null} means this is the tenant's current stay.
 *
 * <p>The room is stored as a plain id plus a code/description snapshot (no foreign key), so history
 * survives a room being renamed or deleted.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "tenancy_record")
public class TenancyRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "tenant_id", nullable = false)
    private Tenant tenant;

    private Long roomId;
    private String roomCode;
    private String roomDescription;

    /** Monthly rent in force for this stay. For the current stay the live room rent is used instead. */
    private BigDecimal rentalAmount;

    @Column(nullable = false)
    private LocalDate startDate;

    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    private TenancyEndReason endReason;

    private LocalDateTime createdAt;

    @PrePersist
    void prePersist() {
        this.createdAt = LocalDateTime.now();
    }
}