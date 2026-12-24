package za.co.tms.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import za.co.tms.domain.TenancyRecord;

import java.util.List;
import java.util.Optional;

public interface TenancyRecordRepository extends JpaRepository<TenancyRecord, Long> {

    List<TenancyRecord> findByTenantIdOrderByStartDateAscIdAsc(Integer tenantId);

    Optional<TenancyRecord> findFirstByTenantIdAndEndDateIsNullOrderByStartDateDesc(Integer tenantId);

    boolean existsByTenantId(Integer tenantId);
}