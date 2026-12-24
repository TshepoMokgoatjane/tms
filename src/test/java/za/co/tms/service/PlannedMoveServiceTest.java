package za.co.tms.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.tms.domain.PlannedMove;
import za.co.tms.domain.PlannedMoveStatus;
import za.co.tms.domain.PlannedMoveType;
import za.co.tms.domain.Room;
import za.co.tms.domain.Tenant;
import za.co.tms.domain.TenantStatus;
import za.co.tms.dto.PlannedMoveRequest;
import za.co.tms.exception.InvalidPlannedMoveException;
import za.co.tms.repository.PlannedMoveRepository;
import za.co.tms.repository.RoomRepository;
import za.co.tms.repository.TenantRepository;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlannedMoveServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);
    private static final LocalDate MOVE_DAY = LocalDate.of(2027, 1, 1);

    @Mock private PlannedMoveRepository plannedMoveRepository;
    @Mock private TenantRepository tenantRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private TenantService tenantService;

    private PlannedMoveService service;

    /** In-memory store standing in for the planned_move table. */
    private final List<PlannedMove> store = new ArrayList<>();

    private Room b2;
    private Room a11;
    private Tenant b2Tenant;
    private Tenant nkuli;
    private Tenant newTenant;

    @BeforeEach
    void setUp() {
        TransactionTemplate tx = new TransactionTemplate(mock(PlatformTransactionManager.class)) {
            @Override
            public <T> T execute(org.springframework.transaction.support.TransactionCallback<T> action) {
                TransactionStatus status = new SimpleTransactionStatus();
                return action.doInTransaction(status);
            }
        };
        Clock clock = Clock.fixed(TODAY.atStartOfDay(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        service = new PlannedMoveService(plannedMoveRepository, tenantRepository, roomRepository, tenantService, tx, clock);

        b2 = room(2L, "B2");
        a11 = room(11L, "A11");
        b2Tenant = tenant(1, "Thabo", b2);
        nkuli = tenant(2, "Nkuli", a11);
        newTenant = tenant(3, "Lerato", null);

        lenient().when(plannedMoveRepository.save(any(PlannedMove.class))).thenAnswer(inv -> persist(inv.getArgument(0)));
        lenient().when(plannedMoveRepository.saveAndFlush(any(PlannedMove.class))).thenAnswer(inv -> persist(inv.getArgument(0)));
        lenient().when(plannedMoveRepository.findById(anyLong())).thenAnswer(inv ->
                store.stream().filter(m -> m.getId().equals(inv.getArgument(0))).findFirst());
        lenient().when(plannedMoveRepository.findFirstByTenantIdAndStatus(any(), eq(PlannedMoveStatus.PENDING)))
                .thenAnswer(inv -> pending().stream()
                        .filter(m -> m.getTenant().getId().equals(inv.getArgument(0))).findFirst());
        lenient().when(plannedMoveRepository.findByTargetRoomIdAndTypeAndStatus(anyLong(), eq(PlannedMoveType.ROOM_MOVE), eq(PlannedMoveStatus.PENDING)))
                .thenAnswer(inv -> pending().stream()
                        .filter(m -> m.getTargetRoom() != null && m.getTargetRoom().getId().equals(inv.getArgument(0)))
                        .toList());
        lenient().when(plannedMoveRepository.findByStatusAndEffectiveDateLessThanEqualOrderByEffectiveDateAscIdAsc(eq(PlannedMoveStatus.PENDING), any()))
                .thenAnswer(inv -> pending().stream()
                        .filter(m -> !m.getEffectiveDate().isAfter(inv.getArgument(1))).toList());
        lenient().when(tenantRepository.findByRoomIdAndTenantStatusNot(anyLong(), eq(TenantStatus.INACTIVE)))
                .thenAnswer(inv -> List.of(b2Tenant, nkuli, newTenant).stream()
                        .filter(t -> t.getTenantStatus() != TenantStatus.INACTIVE)
                        .filter(t -> t.getRoom() != null && t.getRoom().getId().equals(inv.getArgument(0)))
                        .findFirst());
        lenient().when(roomRepository.findById(2L)).thenReturn(Optional.of(b2));
        lenient().when(roomRepository.findById(11L)).thenReturn(Optional.of(a11));
        lenient().when(tenantService.findTenantById(1)).thenReturn(b2Tenant);
        lenient().when(tenantService.findTenantById(2)).thenReturn(nkuli);
        lenient().when(tenantService.findTenantById(3)).thenReturn(newTenant);

        // Stand-ins for the real tenant changes the service delegates to TenantService.
        lenient().doAnswer(inv -> {
            Tenant t = inv.getArgument(0);
            t.setTenantStatus(TenantStatus.INACTIVE);
            t.setRoom(null);
            return null;
        }).when(tenantService).deactivateTenant(any(Tenant.class), any(LocalDate.class));
        lenient().when(tenantService.moveIntoRoom(any(Tenant.class), any(Room.class), any(LocalDate.class)))
                .thenAnswer(inv -> {
                    Tenant t = inv.getArgument(0);
                    t.setRoom(inv.getArgument(1));
                    return t;
                });
    }

    @Test
    void chainedMovesAreAcceptedAndAppliedInOrderOnTheDay() {
        // Scheduled in the "wrong" order on purpose: the new A11 tenant first, B2 move-out last.
        service.schedule(request(1, PlannedMoveType.MOVE_OUT, null, MOVE_DAY)); // B2 tenant leaves
        service.schedule(request(2, PlannedMoveType.ROOM_MOVE, 2L, MOVE_DAY));   // Nkuli A11 -> B2
        PlannedMove last = service.schedule(request(3, PlannedMoveType.ROOM_MOVE, 11L, MOVE_DAY)); // new tenant -> A11

        // Make the pass order unfavourable: newest first.
        store.sort((x, y) -> Long.compare(y.getId(), x.getId()));

        int applied = service.applyDueMoves(MOVE_DAY);

        assertEquals(3, applied);
        assertEquals(TenantStatus.INACTIVE, b2Tenant.getTenantStatus());
        assertEquals(b2, nkuli.getRoom());
        assertEquals(a11, newTenant.getRoom());
        assertEquals(PlannedMoveStatus.APPLIED, last.getStatus());
        verify(tenantService).deactivateTenant(b2Tenant, MOVE_DAY);
    }

    @Test
    void roomMoveIsRejectedWhenOccupantHasNoPlannedMove() {
        InvalidPlannedMoveException ex = assertThrows(InvalidPlannedMoveException.class,
                () -> service.schedule(request(2, PlannedMoveType.ROOM_MOVE, 2L, MOVE_DAY)));
        assertTrue(ex.getMessage().contains("has no planned move"));
    }

    @Test
    void roomMoveIsRejectedWhenOccupantLeavesAfterTheDate() {
        service.schedule(request(1, PlannedMoveType.MOVE_OUT, null, MOVE_DAY.plusDays(5)));
        InvalidPlannedMoveException ex = assertThrows(InvalidPlannedMoveException.class,
                () -> service.schedule(request(2, PlannedMoveType.ROOM_MOVE, 2L, MOVE_DAY)));
        assertTrue(ex.getMessage().contains("until " + MOVE_DAY.plusDays(5)));
    }

    @Test
    void secondReservationForTheSameRoomIsRejected() {
        service.schedule(request(1, PlannedMoveType.MOVE_OUT, null, MOVE_DAY));
        service.schedule(request(2, PlannedMoveType.ROOM_MOVE, 2L, MOVE_DAY));
        assertThrows(InvalidPlannedMoveException.class,
                () -> service.schedule(request(3, PlannedMoveType.ROOM_MOVE, 2L, MOVE_DAY)));
    }

    @Test
    void pastDateIsRejected() {
        assertThrows(InvalidPlannedMoveException.class,
                () -> service.schedule(request(1, PlannedMoveType.MOVE_OUT, null, TODAY.minusDays(1))));
    }

    @Test
    void cancellingAMoveOutThatAnotherMoveDependsOnIsRejected() {
        PlannedMove moveOut = service.schedule(request(1, PlannedMoveType.MOVE_OUT, null, MOVE_DAY));
        service.schedule(request(2, PlannedMoveType.ROOM_MOVE, 2L, MOVE_DAY));

        assertThrows(InvalidPlannedMoveException.class, () -> service.cancel(moveOut.getId()));

        PlannedMoveRequest later = request(1, null, null, MOVE_DAY.plusDays(3));
        assertThrows(InvalidPlannedMoveException.class, () -> service.update(moveOut.getId(), later));
    }

    @Test
    void moveIntoAStillOccupiedRoomWaitsInsteadOfFailing() {
        PlannedMove moveOut = service.schedule(request(1, PlannedMoveType.MOVE_OUT, null, MOVE_DAY));
        PlannedMove moveIn = service.schedule(request(2, PlannedMoveType.ROOM_MOVE, 2L, MOVE_DAY));
        // The B2 tenant's move-out is cancelled outside the normal path; Nkuli's move must wait.
        moveOut.setStatus(PlannedMoveStatus.CANCELLED);

        int applied = service.applyDueMoves(MOVE_DAY);

        assertEquals(0, applied);
        assertEquals(PlannedMoveStatus.PENDING, moveIn.getStatus());
        assertTrue(moveIn.getStatusMessage().startsWith("Waiting for"));
        assertEquals(a11, nkuli.getRoom());
    }

    @Test
    void movesDatedInTheFutureAreNotApplied() {
        service.schedule(request(1, PlannedMoveType.MOVE_OUT, null, MOVE_DAY));
        assertEquals(0, service.applyDueMoves(TODAY));
        verify(tenantService, never()).deactivateTenant(any(), any());
    }

    // ===================== helpers =====================

    private List<PlannedMove> pending() {
        return store.stream().filter(m -> m.getStatus() == PlannedMoveStatus.PENDING).toList();
    }

    private PlannedMove persist(PlannedMove move) {
        if (move.getId() == null) {
            move.setId((long) store.size() + 1);
            store.add(move);
        }
        return move;
    }

    private static PlannedMoveRequest request(Integer tenantId, PlannedMoveType type, Long roomId, LocalDate date) {
        PlannedMoveRequest r = new PlannedMoveRequest();
        r.setTenantId(tenantId);
        r.setType(type);
        r.setTargetRoomId(roomId);
        r.setEffectiveDate(date);
        return r;
    }

    private static Room room(Long id, String code) {
        Room r = new Room();
        r.setId(id);
        r.setCode(code);
        r.setDescription("Room " + code);
        return r;
    }

    private static Tenant tenant(Integer id, String name, Room room) {
        Tenant t = new Tenant();
        t.setId(id);
        t.setName(name);
        t.setSurname("Test");
        t.setTenantStatus(TenantStatus.ACTIVE);
        t.setRoom(room);
        return t;
    }
}
