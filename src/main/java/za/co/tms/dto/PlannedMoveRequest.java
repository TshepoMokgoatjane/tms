package za.co.tms.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import za.co.tms.domain.PlannedMoveType;

import java.time.LocalDate;

/** Body for scheduling or editing a planned move. {@code targetRoomId} is only used for ROOM_MOVE. */
@Getter
@Setter
@NoArgsConstructor
public class PlannedMoveRequest {
    private Integer tenantId;
    private PlannedMoveType type;
    private Long targetRoomId;
    private LocalDate effectiveDate;
    private String note;
}