package za.co.tms.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.tms.domain.Tenant;
import za.co.tms.domain.TenantStatus;
import za.co.tms.repository.TenantRepository;
import za.co.tms.service.TenancyHistoryService;

import java.time.LocalDate;

/**
 * One-off, idempotent backfill: gives every tenant who currently holds a room and has no tenancy
 * history a starting record (room now, rent now, from the lease start date). Safe to run on every
 * start-up; tenants that already have history are skipped.
 */
@Slf4j
@Component
public class TenancyHistoryBackfill implements CommandLineRunner {

    private final TenantRepository tenantRepository;
    private final TenancyHistoryService tenancyHistoryService;

    public TenancyHistoryBackfill(TenantRepository tenantRepository, TenancyHistoryService tenancyHistoryService) {
        this.tenantRepository = tenantRepository;
        this.tenancyHistoryService = tenancyHistoryService;
    }

    @Override
    @Transactional
    public void run(String... args) {
        int created = 0;
        for (Tenant tenant : tenantRepository.findAll()) {
            if (tenant.getTenantStatus() == TenantStatus.INACTIVE || tenant.getRoom() == null) {
                continue;
            }
            if (tenancyHistoryService.hasHistory(tenant.getId())) {
                continue;
            }
            LocalDate start = tenant.getLeaseStartDate() != null ? tenant.getLeaseStartDate() : LocalDate.now();
            tenancyHistoryService.open(tenant, tenant.getRoom(), start);
            created++;
        }
        if (created > 0) {
            log.info("Tenancy history backfill created {} starting record(s)", created);
        }
    }
}