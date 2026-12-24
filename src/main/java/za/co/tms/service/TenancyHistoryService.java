package za.co.tms.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.tms.domain.Room;
import za.co.tms.domain.TenancyEndReason;
import za.co.tms.domain.TenancyRecord;
import za.co.tms.domain.Tenant;
import za.co.tms.dto.TenancyRecordDTO;
import za.co.tms.repository.TenancyRecordRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Keeps a per-tenant history of which room they lived in, when, and at what rent. Rent for a
 * closed stay is the snapshot taken when it started; rent for the current stay follows the live
 * room rent so a rent increase on the room still applies.
 */
@Service
public class TenancyHistoryService {

    private static final Logger LOGGER = LoggerFactory.getLogger(TenancyHistoryService.class);

    private final TenancyRecordRepository tenancyRecordRepository;

    @Autowired
    public TenancyHistoryService(TenancyRecordRepository tenancyRecordRepository) {
        this.tenancyRecordRepository = tenancyRecordRepository;
    }

    /** Starts a new stay for the tenant in the given room on the given date. */
    public TenancyRecord open(Tenant tenant, Room room, LocalDate startDate) {
        TenancyRecord record = new TenancyRecord();
        record.setTenant(tenant);
        record.setRoomId(room.getId());
        record.setRoomCode(room.getCode());
        record.setRoomDescription(room.getDescription());
        record.setRentalAmount(room.getRentalAmount());
        record.setStartDate(startDate);
        LOGGER.info("Tenancy started: tenant {} in room {} from {}", tenant.getId(), room.getCode(), startDate);
        return tenancyRecordRepository.save(record);
    }

    /** Ends the tenant's current stay (if any) on the given date. */
    public void closeCurrent(Tenant tenant, LocalDate endDate, TenancyEndReason reason) {
        if (tenant.getId() == null) {
            return;
        }
        Optional<TenancyRecord> current =
                tenancyRecordRepository.findFirstByTenantIdAndEndDateIsNullOrderByStartDateDesc(tenant.getId());
        current.ifPresent(record -> {
            // Never end a stay before it began (e.g. lease start dated in the future).
            record.setEndDate(endDate.isBefore(record.getStartDate()) ? record.getStartDate() : endDate);
            record.setEndReason(reason);
            tenancyRecordRepository.save(record);
            LOGGER.info("Tenancy ended: tenant {} room {} on {} ({})",
                    tenant.getId(), record.getRoomCode(), record.getEndDate(), reason);
        });
    }

    public boolean hasHistory(Integer tenantId) {
        return tenancyRecordRepository.existsByTenantId(tenantId);
    }

    public boolean hasOpenRecord(Integer tenantId) {
        return tenantId != null
                && tenancyRecordRepository.findFirstByTenantIdAndEndDateIsNullOrderByStartDateDesc(tenantId).isPresent();
    }

    @Transactional(readOnly = true)
    public List<TenancyRecordDTO> getHistory(Tenant tenant) {
        return tenancyRecordRepository.findByTenantIdOrderByStartDateAscIdAsc(tenant.getId()).stream()
                .map(r -> new TenancyRecordDTO(r, rentFor(r, tenant)))
                .toList();
    }

    /**
     * Total rent expected from a tenant over {@code months} monthly periods counted from
     * {@code leaseStart}. The rent for month i is the rent of the stay that covers the date
     * {@code leaseStart + i months}, so a room move part-way through a lease changes the rent only
     * from the month it applies, not for the whole lease.
     */
    @Transactional(readOnly = true)
    public BigDecimal expectedRent(Tenant tenant, LocalDate leaseStart, long months) {
        BigDecimal liveRent = tenant.getRentalAmount() != null ? tenant.getRentalAmount() : BigDecimal.ZERO;
        List<TenancyRecord> records = tenant.getId() == null ? List.of()
                : tenancyRecordRepository.findByTenantIdOrderByStartDateAscIdAsc(tenant.getId());
        if (records.isEmpty()) {
            return liveRent.multiply(BigDecimal.valueOf(months));
        }

        BigDecimal total = BigDecimal.ZERO;
        for (long i = 0; i < months; i++) {
            LocalDate due = leaseStart.plusMonths(i);
            total = total.add(rentOn(records, due, tenant, liveRent));
        }
        return total;
    }

    private BigDecimal rentOn(List<TenancyRecord> records, LocalDate date, Tenant tenant, BigDecimal liveRent) {
        for (TenancyRecord record : records) {
            boolean started = !record.getStartDate().isAfter(date);
            boolean notEnded = record.getEndDate() == null || date.isBefore(record.getEndDate());
            if (started && notEnded) {
                return rentFor(record, tenant);
            }
        }
        // Date falls before the first recorded stay: use the earliest known rent.
        TenancyRecord first = records.get(0);
        if (date.isBefore(first.getStartDate())) {
            return rentFor(first, tenant);
        }
        // Date falls in a gap or after the last closed stay: fall back to the live rent.
        return liveRent;
    }

    private BigDecimal rentFor(TenancyRecord record, Tenant tenant) {
        boolean isCurrent = record.getEndDate() == null;
        if (isCurrent && tenant.getRoom() != null && tenant.getRentalAmount() != null) {
            return tenant.getRentalAmount();
        }
        return record.getRentalAmount() != null ? record.getRentalAmount() : BigDecimal.ZERO;
    }
}