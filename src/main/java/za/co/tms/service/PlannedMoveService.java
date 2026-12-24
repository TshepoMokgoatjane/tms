package za.co.tms.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.tms.domain.PlannedMove;
import za.co.tms.domain.PlannedMoveStatus;
import za.co.tms.domain.PlannedMoveType;
import za.co.tms.domain.Room;
import za.co.tms.domain.Tenant;
import za.co.tms.domain.TenantStatus;
import za.co.tms.dto.PlannedMoveRequest;
import za.co.tms.exception.InvalidPlannedMoveException;
import za.co.tms.exception.RoomNotFoundException;
import za.co.tms.repository.PlannedMoveRepository;
import za.co.tms.repository.RoomRepository;
import za.co.tms.repository.TenantRepository;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Schedules move-outs and room moves for a future date and applies them when the date arrives.
 *
 * <p>A move dated D takes effect on D: the tenancy record for the old room ends on D and the one for
 * the new room starts on D. A room move is accepted only when, on its date, the target room will be
 * free: nobody holds it, or its current holder has their own move out of it on or before that date.
 * That lets a chain such as "B2 tenants leave, Nkuli moves A11 to B2, a new tenant moves into A11"
 * be scheduled up front and applied in the right order on the day.
 *
 * <p>A tenant with no room and an ACTIVE status is a new tenant waiting for a scheduled first move-in.
 */
@Service
public class PlannedMoveService {

    private static final Logger LOGGER = LoggerFactory.getLogger(PlannedMoveService.class);

    private final PlannedMoveRepository plannedMoveRepository;
    private final TenantRepository tenantRepository;
    private final RoomRepository roomRepository;
    private final TenantService tenantService;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    @Autowired
    public PlannedMoveService(PlannedMoveRepository plannedMoveRepository, TenantRepository tenantRepository,
                              RoomRepository roomRepository, TenantService tenantService,
                              PlatformTransactionManager transactionManager) {
        this(plannedMoveRepository, tenantRepository, roomRepository, tenantService,
                new TransactionTemplate(transactionManager), Clock.systemDefaultZone());
    }

    PlannedMoveService(PlannedMoveRepository plannedMoveRepository, TenantRepository tenantRepository,
                       RoomRepository roomRepository, TenantService tenantService,
                       TransactionTemplate transactionTemplate, Clock clock) {
        this.plannedMoveRepository = plannedMoveRepository;
        this.tenantRepository = tenantRepository;
        this.roomRepository = roomRepository;
        this.tenantService = tenantService;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    // ===================== Queries =====================

    public List<PlannedMove> findPending() {
        return plannedMoveRepository.findByStatusOrderByEffectiveDateAscIdAsc(PlannedMoveStatus.PENDING);
    }

    public List<PlannedMove> findByTenant(Integer tenantId) {
        return plannedMoveRepository.findByTenantIdOrderByEffectiveDateDescIdDesc(tenantId);
    }

    // ===================== Schedule / edit / cancel =====================

    @Transactional
    public PlannedMove schedule(PlannedMoveRequest request) {
        if (request.getTenantId() == null) {
            throw new InvalidPlannedMoveException("Select the tenant to move.");
        }
        Tenant tenant = tenantService.findTenantById(request.getTenantId());
        if (tenant.getTenantStatus() == TenantStatus.INACTIVE) {
            throw new InvalidPlannedMoveException("This tenant is inactive. Reactivate them before planning a move.");
        }
        plannedMoveRepository.findFirstByTenantIdAndStatus(tenant.getId(), PlannedMoveStatus.PENDING)
                .ifPresent(existing -> {
                    throw new InvalidPlannedMoveException("This tenant already has a planned move on "
                            + existing.getEffectiveDate() + ". Edit or cancel it instead.");
                });

        PlannedMove move = new PlannedMove();
        move.setTenant(tenant);
        move.setStatus(PlannedMoveStatus.PENDING);
        applyRequest(move, request, true);
        PlannedMove saved = plannedMoveRepository.save(move);
        LOGGER.info("Planned {} for tenant {} on {}", saved.getType(), tenant.getId(), saved.getEffectiveDate());
        return saved;
    }

    @Transactional
    public PlannedMove update(Long id, PlannedMoveRequest request) {
        PlannedMove move = findPendingById(id);
        LocalDate oldDate = move.getEffectiveDate();
        applyRequest(move, request, false);
        // A later date must not strand a move that is waiting for this tenant's room.
        if (move.getEffectiveDate().isAfter(oldDate)) {
            assertNoDependents(move, move.getEffectiveDate());
        }
        return plannedMoveRepository.save(move);
    }

    @Transactional
    public PlannedMove cancel(Long id) {
        PlannedMove move = findPendingById(id);
        assertNoDependents(move, null);
        move.setStatus(PlannedMoveStatus.CANCELLED);
        move.setStatusMessage("Cancelled by admin");
        LOGGER.info("Cancelled planned move {} for tenant {}", id, move.getTenant().getId());
        return plannedMoveRepository.save(move);
    }

    private PlannedMove findPendingById(Long id) {
        PlannedMove move = plannedMoveRepository.findById(id)
                .orElseThrow(() -> new InvalidPlannedMoveException("Planned move " + id + " not found."));
        if (move.getStatus() != PlannedMoveStatus.PENDING) {
            throw new InvalidPlannedMoveException("Only pending moves can be changed. This one is "
                    + move.getStatus().name().toLowerCase() + ".");
        }
        return move;
    }

    private void applyRequest(PlannedMove move, PlannedMoveRequest request, boolean isNew) {
        PlannedMoveType type = isNew ? request.getType() : move.getType();
        if (type == null) {
            throw new InvalidPlannedMoveException("Choose whether this is a move-out or a room move.");
        }
        LocalDate date = request.getEffectiveDate();
        if (date == null) {
            throw new InvalidPlannedMoveException("Pick the date the move takes effect.");
        }
        if (date.isBefore(LocalDate.now(clock))) {
            throw new InvalidPlannedMoveException("The move date cannot be in the past.");
        }

        Tenant tenant = move.getTenant();
        Room target = null;
        if (type == PlannedMoveType.MOVE_OUT) {
            if (tenant.getRoom() == null) {
                throw new InvalidPlannedMoveException("This tenant has no room to move out of.");
            }
        } else {
            if (request.getTargetRoomId() == null) {
                throw new InvalidPlannedMoveException("Select the room the tenant is moving into.");
            }
            target = roomRepository.findById(request.getTargetRoomId())
                    .orElseThrow(() -> new RoomNotFoundException("Room not found"));
            if (tenant.getRoom() != null && tenant.getRoom().getId().equals(target.getId())) {
                throw new InvalidPlannedMoveException("The tenant is already in room " + target.getCode() + ".");
            }
            assertRoomFreeOn(target, date, tenant, move.getId());
        }

        move.setType(type);
        move.setTargetRoom(target);
        move.setEffectiveDate(date);
        move.setNote(request.getNote());
        move.setStatusMessage(null);
    }

    /**
     * Checks that {@code room} will be free for {@code mover} on {@code date}: no other pending move
     * targets it, and its current holder (if any) leaves it on or before that date.
     */
    private void assertRoomFreeOn(Room room, LocalDate date, Tenant mover, Long ignoreMoveId) {
        for (PlannedMove other : plannedMoveRepository.findByTargetRoomIdAndTypeAndStatus(
                room.getId(), PlannedMoveType.ROOM_MOVE, PlannedMoveStatus.PENDING)) {
            if (!Objects.equals(other.getId(), ignoreMoveId) && !other.getTenant().getId().equals(mover.getId())) {
                throw new InvalidPlannedMoveException("Room " + room.getCode() + " is already reserved for "
                        + other.getTenant().getName() + " " + other.getTenant().getSurname()
                        + " from " + other.getEffectiveDate() + ".");
            }
        }

        Optional<Tenant> holder = tenantRepository.findByRoomIdAndTenantStatusNot(room.getId(), TenantStatus.INACTIVE)
                .filter(t -> !t.getId().equals(mover.getId()));
        if (holder.isEmpty()) {
            return;
        }
        Tenant occupant = holder.get();
        Optional<PlannedMove> leaving = plannedMoveRepository
                .findFirstByTenantIdAndStatus(occupant.getId(), PlannedMoveStatus.PENDING);
        String who = occupant.getName() + " " + occupant.getSurname();
        if (leaving.isEmpty()) {
            throw new InvalidPlannedMoveException("Room " + room.getCode() + " is occupied by " + who
                    + ", who has no planned move. Plan their move-out or room move first.");
        }
        if (leaving.get().getEffectiveDate().isAfter(date)) {
            throw new InvalidPlannedMoveException("Room " + room.getCode() + " is occupied by " + who
                    + " until " + leaving.get().getEffectiveDate() + ". Pick that date or later.");
        }
    }

    /**
     * Rejects cancelling (newDate == null) or postponing a move when another pending move is waiting
     * for the room this tenant is leaving.
     */
    private void assertNoDependents(PlannedMove move, LocalDate newDate) {
        Room vacating = move.getTenant().getRoom();
        if (vacating == null) {
            return;
        }
        for (PlannedMove dependent : plannedMoveRepository.findByTargetRoomIdAndTypeAndStatus(
                vacating.getId(), PlannedMoveType.ROOM_MOVE, PlannedMoveStatus.PENDING)) {
            if (newDate == null || dependent.getEffectiveDate().isBefore(newDate)) {
                throw new InvalidPlannedMoveException(dependent.getTenant().getName() + " "
                        + dependent.getTenant().getSurname() + " is planned to move into " + vacating.getCode()
                        + " on " + dependent.getEffectiveDate() + ". Change or cancel that move first.");
            }
        }
    }

    // ===================== Apply =====================

    /**
     * Applies every pending move dated on or before {@code today}, oldest first. Moves out of a room
     * are applied before the moves into it: the list is retried until no more moves can be applied,
     * so a chain resolves in any order. Each move runs in its own transaction so one failure does not
     * undo the others. A move whose room is still held stays pending with a message and is retried
     * on the next run.
     *
     * @return the number of moves applied
     */
    public int applyDueMoves(LocalDate today) {
        List<Long> remaining = new ArrayList<>(plannedMoveRepository
                .findByStatusAndEffectiveDateLessThanEqualOrderByEffectiveDateAscIdAsc(PlannedMoveStatus.PENDING, today)
                .stream().map(PlannedMove::getId).toList());
        int applied = 0;
        boolean progress = true;
        while (progress && !remaining.isEmpty()) {
            progress = false;
            for (Long id : new ArrayList<>(remaining)) {
                Outcome outcome;
                try {
                    outcome = transactionTemplate.execute(status -> applyOne(id));
                } catch (RuntimeException e) {
                    LOGGER.error("Planned move {} failed: {}", id, e.getMessage(), e);
                    transactionTemplate.executeWithoutResult(status -> markFailed(id, e.getMessage()));
                    outcome = Outcome.DONE;
                }
                if (outcome == Outcome.APPLIED) {
                    applied++;
                }
                if (outcome != Outcome.WAITING) {
                    remaining.remove(id);
                    progress = true;
                }
            }
        }
        LOGGER.info("Planned moves on {}: {} applied, {} still waiting", today, applied, remaining.size());
        return applied;
    }

    private enum Outcome { APPLIED, WAITING, DONE }

    private Outcome applyOne(Long id) {
        PlannedMove move = plannedMoveRepository.findById(id).orElse(null);
        if (move == null || move.getStatus() != PlannedMoveStatus.PENDING) {
            return Outcome.DONE;
        }
        Tenant tenant = move.getTenant();
        LocalDate date = move.getEffectiveDate();

        if (tenant.getTenantStatus() == TenantStatus.INACTIVE) {
            move.setStatus(PlannedMoveStatus.CANCELLED);
            move.setStatusMessage("Tenant was already inactive");
            plannedMoveRepository.save(move);
            return Outcome.DONE;
        }

        if (move.getType() == PlannedMoveType.MOVE_OUT) {
            // Mark applied first: deactivation cancels whatever is still pending for the tenant.
            markApplied(move);
            tenantService.deactivateTenant(tenant, date);
            LOGGER.info("Applied planned move-out for tenant {} on {}", tenant.getId(), date);
            return Outcome.APPLIED;
        }

        Room target = roomRepository.findById(move.getTargetRoom().getId())
                .orElseThrow(() -> new RoomNotFoundException("Room not found"));
        Optional<Tenant> holder = tenantRepository.findByRoomIdAndTenantStatusNot(target.getId(), TenantStatus.INACTIVE)
                .filter(t -> !t.getId().equals(tenant.getId()));
        if (holder.isPresent()) {
            move.setStatusMessage("Waiting for " + holder.get().getName() + " " + holder.get().getSurname()
                    + " to leave room " + target.getCode());
            plannedMoveRepository.save(move);
            return Outcome.WAITING;
        }
        markApplied(move);
        tenantService.moveIntoRoom(tenant, target, date);
        LOGGER.info("Applied planned room move for tenant {} into {} on {}", tenant.getId(), target.getCode(), date);
        return Outcome.APPLIED;
    }

    private void markApplied(PlannedMove move) {
        move.setStatus(PlannedMoveStatus.APPLIED);
        move.setStatusMessage(null);
        move.setAppliedAt(LocalDateTime.now(clock));
        plannedMoveRepository.saveAndFlush(move);
    }

    private void markFailed(Long id, String message) {
        plannedMoveRepository.findById(id).ifPresent(move -> {
            move.setStatus(PlannedMoveStatus.FAILED);
            move.setStatusMessage(message != null && message.length() > 490 ? message.substring(0, 490) : message);
            plannedMoveRepository.save(move);
        });
    }
}