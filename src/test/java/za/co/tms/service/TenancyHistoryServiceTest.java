package za.co.tms.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.tms.domain.Room;
import za.co.tms.domain.TenancyEndReason;
import za.co.tms.domain.TenancyRecord;
import za.co.tms.domain.Tenant;
import za.co.tms.repository.TenancyRecordRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TenancyHistoryServiceTest {

    @Mock
    private TenancyRecordRepository repository;

    @InjectMocks
    private TenancyHistoryService service;

    @Test
    void expectedRentChargesEachMonthAtTheRentOfTheRoomHeldThen() {
        Room b2 = room(2L, "B2", "5000");
        Tenant nkuli = tenant(b2);

        // A11 at R4000 from 1 Jan 2026, then B2 (now R5000) from 1 Jan 2027.
        TenancyRecord a11Stay = record(nkuli, "A11", "4000", LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 1));
        TenancyRecord b2Stay = record(nkuli, "B2", "4800", LocalDate.of(2027, 1, 1), null);
        when(repository.findByTenantIdOrderByStartDateAscIdAsc(7)).thenReturn(List.of(a11Stay, b2Stay));

        // 14 months from 1 Jan 2026: 12 at R4000, 2 at the live B2 rent of R5000.
        BigDecimal expected = service.expectedRent(nkuli, LocalDate.of(2026, 1, 1), 14);

        assertEquals(new BigDecimal("58000"), expected);
    }

    @Test
    void expectedRentWithoutHistoryUsesCurrentRent() {
        Tenant tenant = tenant(room(1L, "A1", "3000"));
        when(repository.findByTenantIdOrderByStartDateAscIdAsc(7)).thenReturn(List.of());

        assertEquals(new BigDecimal("9000"), service.expectedRent(tenant, LocalDate.of(2026, 1, 1), 3));
    }

    @Test
    void closeCurrentNeverEndsAStayBeforeItStarted() {
        Tenant tenant = tenant(null);
        TenancyRecord open = record(tenant, "A3", "3500", LocalDate.of(2027, 2, 1), null);
        when(repository.findFirstByTenantIdAndEndDateIsNullOrderByStartDateDesc(7)).thenReturn(Optional.of(open));

        service.closeCurrent(tenant, LocalDate.of(2027, 1, 1), TenancyEndReason.ROOM_MOVE);

        assertEquals(LocalDate.of(2027, 2, 1), open.getEndDate());
        assertEquals(TenancyEndReason.ROOM_MOVE, open.getEndReason());
        verify(repository).save(open);
    }

    private static Room room(Long id, String code, String rent) {
        Room r = new Room();
        r.setId(id);
        r.setCode(code);
        r.setRentalAmount(new BigDecimal(rent));
        return r;
    }

    private static Tenant tenant(Room room) {
        Tenant t = new Tenant();
        t.setId(7);
        t.setRoom(room);
        return t;
    }

    private static TenancyRecord record(Tenant tenant, String code, String rent, LocalDate start, LocalDate end) {
        TenancyRecord r = new TenancyRecord();
        r.setTenant(tenant);
        r.setRoomCode(code);
        r.setRentalAmount(new BigDecimal(rent));
        r.setStartDate(start);
        r.setEndDate(end);
        return r;
    }
}
