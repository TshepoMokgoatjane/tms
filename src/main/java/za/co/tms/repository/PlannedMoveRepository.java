package za.co.tms.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.tms.domain.PlannedMove;
import za.co.tms.domain.PlannedMoveStatus;
import za.co.tms.domain.PlannedMoveType;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PlannedMoveRepository extends JpaRepository<PlannedMove, Long> {

    List<PlannedMove> findByStatusOrderByEffectiveDateAscIdAsc(PlannedMoveStatus status);

    List<PlannedMove> findByStatusAndEffectiveDateLessThanEqualOrderByEffectiveDateAscIdAsc(
            PlannedMoveStatus status, LocalDate date);

    List<PlannedMove> findByTenantIdOrderByEffectiveDateDescIdDesc(Integer tenantId);

    Optional<PlannedMove> findFirstByTenantIdAndStatus(Integer tenantId, PlannedMoveStatus status);

    List<PlannedMove> findByTenantIdAndStatus(Integer tenantId, PlannedMoveStatus status);

    /** Pending moves that will put a tenant into the given room (a reservation). */
    List<PlannedMove> findByTargetRoomIdAndTypeAndStatus(Long roomId, PlannedMoveType type, PlannedMoveStatus status);
}