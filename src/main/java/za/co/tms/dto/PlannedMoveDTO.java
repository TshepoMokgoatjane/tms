package za.co.tms.dto;

import lombok.Getter;
import za.co.tms.domain.PlannedMove;
import za.co.tms.domain.Room;
import za.co.tms.domain.Tenant;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
public class PlannedMoveDTO {

    private final Long id;
    private final Integer tenantId;
    private final String tenantName;
    private final String type;
    private final String currentRoomCode;
    private final Long targetRoomId;
    private final String targetRoomCode;
    private final String targetRoomNumber;
    private final LocalDate effectiveDate;
    private final String status;
    private final String note;
    private final String statusMessage;
    private final LocalDateTime createdAt;
    private final LocalDateTime appliedAt;

    public PlannedMoveDTO(PlannedMove move) {
        Tenant tenant = move.getTenant();
        Room target = move.getTargetRoom();
        this.id = move.getId();
        this.tenantId = tenant.getId();
        this.tenantName = tenant.getName() + " " + tenant.getSurname();
        this.type = move.getType().name();
        this.currentRoomCode = tenant.getRoom() != null ? tenant.getRoom().getCode() : null;
        this.targetRoomId = target != null ? target.getId() : null;
        this.targetRoomCode = target != null ? target.getCode() : null;
        this.targetRoomNumber = target != null ? target.getRoomNumber() : null;
        this.effectiveDate = move.getEffectiveDate();
        this.status = move.getStatus().name();
        this.note = move.getNote();
        this.statusMessage = move.getStatusMessage();
        this.createdAt = move.getCreatedAt();
        this.appliedAt = move.getAppliedAt();
    }
}