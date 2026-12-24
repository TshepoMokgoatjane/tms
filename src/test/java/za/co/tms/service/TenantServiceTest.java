package za.co.tms.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.tms.exception.RoomAlreadyAssignedException;
import za.co.tms.exception.TenantNotFoundException;
import za.co.tms.domain.AppUser;
import za.co.tms.domain.CoOccupant;
import za.co.tms.domain.Relationship;
import za.co.tms.domain.PlannedMove;
import za.co.tms.domain.PlannedMoveStatus;
import za.co.tms.domain.PlannedMoveType;
import za.co.tms.domain.Room;
import za.co.tms.domain.TenancyEndReason;
import za.co.tms.domain.Status;
import za.co.tms.domain.Tenant;
import za.co.tms.domain.TenantStatus;
import za.co.tms.domain.UserRoles;
import za.co.tms.repository.AppUserRepository;
import za.co.tms.repository.CoOccupantRepository;
import za.co.tms.repository.PlannedMoveRepository;
import za.co.tms.repository.RoomRepository;
import za.co.tms.repository.TenantRepository;
import za.co.tms.validator.TenantValidator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class TenantServiceTest {

    @Mock
    private TenantRepository tenantRepository;

    @Mock
    private TenantValidator tenantValidator;

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private CoOccupantRepository coOccupantRepository;

    @Mock
    private AppUserRepository appUserRepository;

    @Mock
    private TenancyHistoryService tenancyHistoryService;

    @Mock
    private PlannedMoveRepository plannedMoveRepository;

    @InjectMocks
    private TenantService tenantService;

    @Test
    void shouldReturnAllTenants() {
        Tenant tenant = new Tenant();
        tenant.setName("Tshepo");

        when(tenantRepository.findAll()).thenReturn(List.of(tenant));

        List<Tenant> tenants = tenantService.findAllTenants();

        assertEquals(1, tenants.size());
        assertEquals("Tshepo", tenants.get(0).getName());
    }

    @Test
    void shouldReturnTenantByName() {
        String name = "Tshepo";
        Tenant tenant = new Tenant();
        tenant.setName(name);

        when(tenantRepository.findByNameIgnoreCase(name)).thenReturn(Optional.of(tenant));

        Tenant result = tenantService.findTenantByName(name);

        assertEquals(name, result.getName());
    }

    @Test
    void shouldThrowExceptionWhenTenantNotFoundByName() {
        String name = "unknown";

        when(tenantRepository.findByNameIgnoreCase(name)).thenReturn(Optional.empty());

        assertThrows(TenantNotFoundException.class, () -> tenantService.findTenantByName(name));
    }

    @Test
    void shouldReturnTenantById() {
        int tenantId = 1;
        Tenant tenant = new Tenant();
        tenant.setId(tenantId);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));

        Tenant result = tenantService.findTenantById(tenantId);

        assertEquals(tenantId, result.getId());
    }

    @Test
    void shouldThrowExceptionWhenTenantNotFoundById() {
        int tenantId = 999;

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.empty());

        assertThrows(TenantNotFoundException.class, () -> tenantService.findTenantById(tenantId));
    }

    @Test
    void shouldAddTenantSuccessfully() {
        Tenant tenant = new Tenant();
        tenant.setName("New Tenant");

        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Tenant result = tenantService.addTenant(tenant);

        assertNull(result.getId()); // assuming it is set to null before safe

        assertEquals("New Tenant", result.getName());
    }

    // ===================== addTenant room-id guard =====================

    @Test
    void addTenant_withValidRoom_marksRoomOccupiedAndKeepsLink() {
        Room room = new Room();
        room.setId(5L);
        room.setCode("A8");
        room.setOccupied(false);

        Tenant tenant = new Tenant();
        tenant.setName("Incoming");
        tenant.setRoom(room);

        when(roomRepository.findById(5L)).thenReturn(Optional.of(room));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Tenant result = tenantService.addTenant(tenant);

        assertNotNull(result.getRoom(), "A valid room must stay assigned");
        assertEquals("A8", result.getRoom().getCode());
        assertTrue(room.isOccupied(), "Assigned room must be marked occupied");
        verify(roomRepository).save(room);
    }

    @Test
    void addTenant_withRoomHavingNullId_treatsAsNoRoom() {
        // The frontend sends room: { id: "" } -> deserialized as a Room with a null id when no
        // room was selected. The service must NOT call findById(null); it should drop the room.
        Room emptyRoom = new Room(); // id is null
        Tenant tenant = new Tenant();
        tenant.setName("No Room Picked");
        tenant.setRoom(emptyRoom);

        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Tenant result = tenantService.addTenant(tenant);

        assertNull(result.getRoom(), "A room with a null id must be treated as no room");
        // Must never attempt a room lookup with a null id.
        verify(roomRepository, never()).findById(any());
    }

    @Test
    void addTenant_withNullRoom_savesWithoutRoom() {
        Tenant tenant = new Tenant();
        tenant.setName("No Room At All");
        tenant.setRoom(null);

        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Tenant result = tenantService.addTenant(tenant);

        assertNull(result.getRoom());
        verify(roomRepository, never()).findById(any());
    }

    // ===================== One-tenant-per-room guard on create =====================

    @Test
    void addTenant_intoRoomHeldByActiveTenant_throwsAndDoesNotSave() {
        Room room = new Room();
        room.setId(5L);
        room.setCode("A2");
        room.setDescription("2 Bedroom Apartment");
        room.setOccupied(true);

        Tenant occupant = new Tenant();
        occupant.setId(42);
        occupant.setTenantStatus(TenantStatus.ACTIVE);
        occupant.setRoom(room);

        Tenant incoming = new Tenant();
        incoming.setName("Incoming");
        incoming.setRoom(room);

        when(roomRepository.findById(5L)).thenReturn(Optional.of(room));
        when(tenantRepository.findByRoomIdAndTenantStatusNot(5L, TenantStatus.INACTIVE))
                .thenReturn(Optional.of(occupant));

        RoomAlreadyAssignedException ex = assertThrows(RoomAlreadyAssignedException.class,
                () -> tenantService.addTenant(incoming));
        assertEquals("Room A2 - 2 Bedroom Apartment is already assigned to another tenant. "
                + "Free the room first before assigning a new tenant.", ex.getMessage());

        verify(tenantRepository, never()).save(any());
    }

    @Test
    void addTenant_intoRoomHeldBySuspendedTenant_throwsAndDoesNotSave() {
        Room room = new Room();
        room.setId(5L);
        room.setCode("A2");
        room.setDescription("2 Bedroom Apartment");
        room.setOccupied(true);

        Tenant occupant = new Tenant();
        occupant.setId(42);
        occupant.setTenantStatus(TenantStatus.SUSPENDED);
        occupant.setRoom(room);

        Tenant incoming = new Tenant();
        incoming.setName("Incoming");
        incoming.setRoom(room);

        when(roomRepository.findById(5L)).thenReturn(Optional.of(room));
        // A SUSPENDED tenant is still non-INACTIVE, so the query (status != INACTIVE) returns them.
        when(tenantRepository.findByRoomIdAndTenantStatusNot(5L, TenantStatus.INACTIVE))
                .thenReturn(Optional.of(occupant));

        assertThrows(RoomAlreadyAssignedException.class, () -> tenantService.addTenant(incoming));
        verify(tenantRepository, never()).save(any());
    }

    @Test
    void addTenant_intoVacantRoom_occupiesRoomAndSaves() {
        Room room = new Room();
        room.setId(5L);
        room.setCode("A2");
        room.setOccupied(false);

        Tenant incoming = new Tenant();
        incoming.setName("Incoming");
        incoming.setRoom(room);

        when(roomRepository.findById(5L)).thenReturn(Optional.of(room));
        when(tenantRepository.findByRoomIdAndTenantStatusNot(5L, TenantStatus.INACTIVE))
                .thenReturn(Optional.empty());
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Tenant result = tenantService.addTenant(incoming);

        assertTrue(room.isOccupied(), "A vacant room must be marked occupied");
        assertNotNull(result.getRoom());
        verify(roomRepository).save(room);
        verify(tenantRepository).save(incoming);
    }

    @Test
    void shouldUpdateTenantSuccessfully() {
        // Arrange
        int tenantId = 1;

        Tenant exisitngTenant = new Tenant();
        exisitngTenant.setId(tenantId);
        exisitngTenant.setName("Old Name");
        exisitngTenant.setSurname("Tenant");
        exisitngTenant.setTenantStatus(TenantStatus.ACTIVE);

        Tenant updatedTenant = new Tenant();
        updatedTenant.setName("New Name");
        updatedTenant.setSurname("Tenant");
        updatedTenant.setTenantStatus(TenantStatus.ACTIVE);

        Room room = new Room();
        room.setId(10L);
        room.setRentalAmount(BigDecimal.valueOf(6000));
        updatedTenant.setRoom(room);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(exisitngTenant));
        // The tenant is gaining a room, so the service looks it up to mark it occupied.
        when(roomRepository.findById(10L)).thenReturn(Optional.of(room));

        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        Tenant result = tenantService.updateTenant(tenantId, updatedTenant);

        // Assert
        assertEquals("New Name", result.getName());
        assertEquals(BigDecimal.valueOf(6000), result.getRentalAmount());
        verify(tenantRepository).findById(tenantId);
        verify(tenantRepository).save(exisitngTenant);
    }

    @Test
    void shouldDeleteTenantByIdSuccessfully() {
        // Arrange
        int tenantId = 1;

        Tenant tenant = new Tenant();
        tenant.setId(tenantId);;
        tenant.setTenantStatus(TenantStatus.ACTIVE);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));

        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        tenantService.deleteTenantById(tenantId);

        // Assert
        assertEquals(TenantStatus.INACTIVE, tenant.getTenantStatus());
        verify(tenantRepository).findById(tenantId);
        verify(tenantRepository).save(tenant);
    }

    // ===================== Re-letting safeguard: detach room on deactivation =====================

    @Test
    void deactivatingTenantViaDelete_freesAndDetachesRoom() {
        // Arrange: an active tenant occupying room A8.
        int tenantId = 1;
        Room room = new Room();
        room.setId(10L);
        room.setCode("A8");
        room.setOccupied(true);

        Tenant tenant = new Tenant();
        tenant.setId(tenantId);
        tenant.setName("Outgoing");
        tenant.setTenantStatus(TenantStatus.ACTIVE);
        tenant.setRoom(room);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        tenantService.deleteTenantById(tenantId);

        // Assert: tenant retired, room freed AND detached so A8 is cleanly available again.
        assertEquals(TenantStatus.INACTIVE, tenant.getTenantStatus());
        assertFalse(room.isOccupied(), "Room should be freed on deactivation");
        assertNull(tenant.getRoom(), "Room must be detached from the outgoing tenant");
        verify(roomRepository).save(room);
        verify(tenantRepository).save(tenant);
    }

    @Test
    void deactivatingTenantViaUpdate_freesAndDetachesRoom() {
        // Arrange: existing active tenant in room A8.
        int tenantId = 1;
        Room room = new Room();
        room.setId(10L);
        room.setCode("A8");
        room.setOccupied(true);

        Tenant existing = new Tenant();
        existing.setId(tenantId);
        existing.setName("Outgoing");
        existing.setTenantStatus(TenantStatus.ACTIVE);
        existing.setRoom(room);

        // Incoming update flips the tenant to INACTIVE (still referencing the room).
        Tenant update = new Tenant();
        update.setName("Outgoing");
        update.setSurname("Tenant");
        update.setTenantStatus(TenantStatus.INACTIVE);
        update.setRoom(room);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(existing));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act
        Tenant result = tenantService.updateTenant(tenantId, update);

        // Assert: room freed and detached from the now-inactive tenant.
        assertEquals(TenantStatus.INACTIVE, result.getTenantStatus());
        assertFalse(room.isOccupied(), "Room should be freed when tenant becomes inactive");
        assertNull(result.getRoom(), "Room must be detached from a deactivated tenant");
        verify(roomRepository).save(room);
    }

    @Test
    void updatingActiveTenant_doesNotDetachRoom() {
        // Guard against over-reach: a normal update of a tenant who STAYS active must keep their
        // room assigned (we only detach on deactivation). Here the tenant keeps the same room.
        int tenantId = 1;
        Room room = new Room();
        room.setId(10L);
        room.setCode("A8");
        room.setOccupied(true);

        Tenant existing = new Tenant();
        existing.setId(tenantId);
        existing.setName("Current");
        existing.setTenantStatus(TenantStatus.ACTIVE);
        existing.setRoom(room);

        Tenant update = new Tenant();
        update.setName("Current Updated");
        update.setSurname("Tenant");
        update.setTenantStatus(TenantStatus.ACTIVE);
        update.setRoom(room);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(existing));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));
        // Room swap branch may look the room up; stub leniently in case it's not reached.
        lenient().when(roomRepository.findById(10L)).thenReturn(Optional.of(room));

        Tenant result = tenantService.updateTenant(tenantId, update);

        assertEquals(TenantStatus.ACTIVE, result.getTenantStatus());
        assertNotNull(result.getRoom(), "An active tenant must keep their room assigned");
        assertEquals("A8", result.getRoom().getCode());
    }

    // ===================== One-tenant-per-room guard on update =====================

    @Test
    void updateTenant_becomingActive_keepsRoomLinkAndOccupies() {
        // Reactivating a tenant must NOT null the room link and must mark the room occupied.
        int tenantId = 1;
        Room room = new Room();
        room.setId(10L);
        room.setCode("A8");
        room.setOccupied(false);

        Tenant existing = new Tenant();
        existing.setId(tenantId);
        existing.setName("Returning");
        existing.setTenantStatus(TenantStatus.INACTIVE);
        existing.setRoom(room);

        Tenant update = new Tenant();
        update.setName("Returning");
        update.setSurname("Tenant");
        update.setTenantStatus(TenantStatus.ACTIVE);
        update.setRoom(room);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(existing));
        when(roomRepository.findById(10L)).thenReturn(Optional.of(room));
        // The room is held by this same tenant (or nobody) — reactivation must still succeed.
        when(tenantRepository.findByRoomIdAndTenantStatusNot(10L, TenantStatus.INACTIVE))
                .thenReturn(Optional.empty());
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Tenant result = tenantService.updateTenant(tenantId, update);

        assertEquals(TenantStatus.ACTIVE, result.getTenantStatus());
        assertNotNull(result.getRoom(), "Reactivation must keep the room link non-null");
        assertEquals("A8", result.getRoom().getCode());
        assertTrue(room.isOccupied(), "Reactivated tenant's room must be occupied");
    }

    @Test
    void updateTenant_intoRoomHeldByDifferentTenant_throwsConflict() {
        int tenantId = 1;

        Room currentRoom = new Room();
        currentRoom.setId(10L);
        currentRoom.setCode("A8");
        currentRoom.setOccupied(true);

        Room targetRoom = new Room();
        targetRoom.setId(20L);
        targetRoom.setCode("A2");
        targetRoom.setDescription("2 Bedroom Apartment");
        targetRoom.setOccupied(true);

        Tenant existing = new Tenant();
        existing.setId(tenantId);
        existing.setName("Mover");
        existing.setTenantStatus(TenantStatus.ACTIVE);
        existing.setRoom(currentRoom);

        Tenant otherOccupant = new Tenant();
        otherOccupant.setId(99);
        otherOccupant.setTenantStatus(TenantStatus.ACTIVE);
        otherOccupant.setRoom(targetRoom);

        Tenant update = new Tenant();
        update.setName("Mover");
        update.setSurname("Tenant");
        update.setTenantStatus(TenantStatus.ACTIVE);
        update.setRoom(targetRoom);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(existing));
        when(roomRepository.findById(20L)).thenReturn(Optional.of(targetRoom));
        when(tenantRepository.findByRoomIdAndTenantStatusNot(20L, TenantStatus.INACTIVE))
                .thenReturn(Optional.of(otherOccupant));

        RoomAlreadyAssignedException ex = assertThrows(RoomAlreadyAssignedException.class,
                () -> tenantService.updateTenant(tenantId, update));
        assertEquals("Room A2 - 2 Bedroom Apartment is already assigned to another tenant. "
                + "Free the room first before assigning a new tenant.", ex.getMessage());

        // The old room must NOT be freed when the swap is rejected (check happens first).
        assertTrue(currentRoom.isOccupied(), "Old room must stay occupied when the swap is rejected");
    }

    @Test
    void updateTenant_keepingOwnRoom_succeeds() {
        // An active tenant keeping their own room: the occupancy check must treat themselves as
        // the occupant and allow the update (same-room path does not even re-check).
        int tenantId = 1;
        Room room = new Room();
        room.setId(10L);
        room.setCode("A8");
        room.setOccupied(true);

        Tenant existing = new Tenant();
        existing.setId(tenantId);
        existing.setName("Stayer");
        existing.setTenantStatus(TenantStatus.ACTIVE);
        existing.setRoom(room);

        Tenant update = new Tenant();
        update.setName("Stayer Updated");
        update.setSurname("Tenant");
        update.setTenantStatus(TenantStatus.ACTIVE);
        update.setRoom(room);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(existing));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(roomRepository.findById(10L)).thenReturn(Optional.of(room));

        Tenant result = tenantService.updateTenant(tenantId, update);

        assertEquals("Stayer Updated", result.getName());
        assertNotNull(result.getRoom(), "Keeping the own room must leave the link intact");
        assertEquals("A8", result.getRoom().getCode());
    }

    // ===================== Cascade: close co-occupants when main tenant is offboarded =====================

    private CoOccupant coOccupant(long id, Status status) {
        CoOccupant c = new CoOccupant();
        c.setId(id);
        c.setName("Dependent");
        c.setSurname("Person");
        c.setRelationship(Relationship.CHILD);
        c.setEmail("dependent" + id + "@testemail.com");
        c.setStatus(status);
        return c;
    }

    @Test
    void deactivatingTenantViaDelete_closesTheirCoOccupants() {
        int tenantId = 1;
        Tenant tenant = new Tenant();
        tenant.setId(tenantId);
        tenant.setName("Main");
        tenant.setTenantStatus(TenantStatus.ACTIVE);

        CoOccupant dep1 = coOccupant(100L, Status.OPEN);
        CoOccupant dep2 = coOccupant(101L, Status.OPEN);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(coOccupantRepository.findByTenantIdAndStatusNot(tenantId, Status.CLOSED))
                .thenReturn(List.of(dep1, dep2));

        tenantService.deleteTenantById(tenantId);

        // Both dependents must be retired (CLOSED) so none is left under the departed parent.
        assertEquals(Status.CLOSED, dep1.getStatus());
        assertEquals(Status.CLOSED, dep2.getStatus());
        verify(coOccupantRepository).saveAll(List.of(dep1, dep2));
    }

    @Test
    void deactivatingTenantViaUpdate_closesTheirCoOccupants() {
        int tenantId = 1;
        Tenant existing = new Tenant();
        existing.setId(tenantId);
        existing.setName("Main");
        existing.setTenantStatus(TenantStatus.ACTIVE);

        Tenant update = new Tenant();
        update.setName("Main");
        update.setSurname("Tenant");
        update.setTenantStatus(TenantStatus.INACTIVE);

        CoOccupant dep = coOccupant(100L, Status.OPEN);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(existing));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(coOccupantRepository.findByTenantIdAndStatusNot(tenantId, Status.CLOSED))
                .thenReturn(List.of(dep));

        tenantService.updateTenant(tenantId, update);

        assertEquals(Status.CLOSED, dep.getStatus(), "Dependent must be closed when main tenant is deactivated");
        verify(coOccupantRepository).saveAll(List.of(dep));
    }

    @Test
    void deactivatingTenantWithNoCoOccupants_doesNotSaveAny() {
        int tenantId = 1;
        Tenant tenant = new Tenant();
        tenant.setId(tenantId);
        tenant.setTenantStatus(TenantStatus.ACTIVE);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(coOccupantRepository.findByTenantIdAndStatusNot(tenantId, Status.CLOSED))
                .thenReturn(List.of());

        tenantService.deleteTenantById(tenantId);

        // Nothing to close -> never call saveAll.
        verify(coOccupantRepository, never()).saveAll(any());
        verify(appUserRepository, never()).saveAll(any());
    }

    @Test
    void deactivatingTenant_closesCoOccupantLoginAccounts() {
        int tenantId = 1;
        Tenant tenant = new Tenant();
        tenant.setId(tenantId);
        tenant.setName("Main");
        tenant.setTenantStatus(TenantStatus.ACTIVE);

        // One active co-occupant login account and one already-closed account for the same tenant.
        AppUser activeAccount = new AppUser();
        activeAccount.setId(500);
        activeAccount.setUsername("dependent-login");
        activeAccount.setRole(UserRoles.CO_OCCUPANT);
        activeAccount.setStatus(Status.OPEN);

        AppUser alreadyClosed = new AppUser();
        alreadyClosed.setId(501);
        alreadyClosed.setUsername("old-dependent");
        alreadyClosed.setRole(UserRoles.CO_OCCUPANT);
        alreadyClosed.setStatus(Status.CLOSED);

        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(coOccupantRepository.findByTenantIdAndStatusNot(tenantId, Status.CLOSED))
                .thenReturn(List.of());
        when(appUserRepository.findByTenantIdAndRole(tenantId, UserRoles.CO_OCCUPANT))
                .thenReturn(List.of(activeAccount, alreadyClosed));

        tenantService.deleteTenantById(tenantId);

        // The active dependent account is closed; the already-closed one is left as-is and only
        // the account(s) that actually changed are persisted.
        assertEquals(Status.CLOSED, activeAccount.getStatus(), "Active co-occupant login must be closed");
        verify(appUserRepository).saveAll(List.of(activeAccount));
    }

    @Test
    void roomSwapEndsTheOldStayAndStartsANewOne() {
        Room a3 = new Room();
        a3.setId(3L);
        a3.setCode("A3");
        Room a1 = new Room();
        a1.setId(1L);
        a1.setCode("A1");

        Tenant existing = new Tenant();
        existing.setId(5);
        existing.setTenantStatus(TenantStatus.ACTIVE);
        existing.setRoom(a3);

        Tenant updated = new Tenant();
        updated.setTenantStatus(TenantStatus.ACTIVE);
        updated.setRoom(a1);

        when(tenantRepository.findById(5)).thenReturn(Optional.of(existing));
        when(roomRepository.findById(1L)).thenReturn(Optional.of(a1));
        when(tenantRepository.findByRoomIdAndTenantStatusNot(1L, TenantStatus.INACTIVE)).thenReturn(Optional.empty());
        when(plannedMoveRepository.findByTargetRoomIdAndTypeAndStatus(1L, PlannedMoveType.ROOM_MOVE, PlannedMoveStatus.PENDING))
                .thenReturn(List.of());
        when(tenantRepository.save(any(Tenant.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Tenant result = tenantService.updateTenant(5, updated);

        assertEquals(a1, result.getRoom());
        assertFalse(a3.isOccupied());
        assertTrue(a1.isOccupied());
        verify(tenancyHistoryService).closeCurrent(existing, LocalDate.now(), TenancyEndReason.ROOM_MOVE);
        verify(tenancyHistoryService).open(existing, a1, LocalDate.now());
    }

    @Test
    void deactivatingEndsTheStayAndCancelsPendingMoves() {
        Room b2 = new Room();
        b2.setId(2L);
        b2.setOccupied(true);
        Tenant tenant = new Tenant();
        tenant.setId(8);
        tenant.setTenantStatus(TenantStatus.ACTIVE);
        tenant.setRoom(b2);

        PlannedMove pending = new PlannedMove();
        pending.setTenant(tenant);
        pending.setType(PlannedMoveType.MOVE_OUT);
        pending.setStatus(PlannedMoveStatus.PENDING);

        when(tenantRepository.findById(8)).thenReturn(Optional.of(tenant));
        when(plannedMoveRepository.findByTenantIdAndStatus(8, PlannedMoveStatus.PENDING)).thenReturn(List.of(pending));

        tenantService.deleteTenantById(8);

        assertEquals(TenantStatus.INACTIVE, tenant.getTenantStatus());
        assertNull(tenant.getRoom());
        assertFalse(b2.isOccupied());
        assertEquals(PlannedMoveStatus.CANCELLED, pending.getStatus());
        verify(tenancyHistoryService).closeCurrent(tenant, LocalDate.now(), TenancyEndReason.MOVE_OUT);
    }

    @Test
    void addingATenantToARoomReservedForSomeoneElseIsRejected() {
        Room a11 = new Room();
        a11.setId(11L);
        a11.setCode("A11");
        a11.setDescription("Bachelor");
        Tenant reservedFor = new Tenant();
        reservedFor.setId(3);
        reservedFor.setName("Lerato");
        reservedFor.setSurname("Mokoena");
        PlannedMove reservation = new PlannedMove();
        reservation.setTenant(reservedFor);
        reservation.setType(PlannedMoveType.ROOM_MOVE);
        reservation.setTargetRoom(a11);
        reservation.setEffectiveDate(LocalDate.of(2027, 1, 1));
        reservation.setStatus(PlannedMoveStatus.PENDING);

        Tenant newTenant = new Tenant();
        newTenant.setRoom(a11);

        when(roomRepository.findById(11L)).thenReturn(Optional.of(a11));
        when(tenantRepository.findByRoomIdAndTenantStatusNot(11L, TenantStatus.INACTIVE)).thenReturn(Optional.empty());
        when(plannedMoveRepository.findByTargetRoomIdAndTypeAndStatus(11L, PlannedMoveType.ROOM_MOVE, PlannedMoveStatus.PENDING))
                .thenReturn(List.of(reservation));

        RoomAlreadyAssignedException ex = assertThrows(RoomAlreadyAssignedException.class,
                () -> tenantService.addTenant(newTenant));
        assertTrue(ex.getMessage().contains("reserved for Lerato Mokoena"));
        verify(tenantRepository, never()).save(any());
    }
}