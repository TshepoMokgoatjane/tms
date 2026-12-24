package za.co.tms.dto;

import lombok.Getter;
import za.co.tms.domain.TenancyRecord;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
public class TenancyRecordDTO {

    private final Long id;
    private final Long roomId;
    private final String roomCode;
    private final String roomDescription;
    private final BigDecimal rentalAmount;
    private final LocalDate startDate;
    private final LocalDate endDate;
    private final String endReason;
    private final boolean current;

    public TenancyRecordDTO(TenancyRecord record, BigDecimal effectiveRent) {
        this.id = record.getId();
        this.roomId = record.getRoomId();
        this.roomCode = record.getRoomCode();
        this.roomDescription = record.getRoomDescription();
        this.rentalAmount = effectiveRent;
        this.startDate = record.getStartDate();
        this.endDate = record.getEndDate();
        this.endReason = record.getEndReason() != null ? record.getEndReason().name() : null;
        this.current = record.getEndDate() == null;
    }
}