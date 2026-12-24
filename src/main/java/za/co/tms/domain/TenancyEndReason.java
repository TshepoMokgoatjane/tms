package za.co.tms.domain;

/** Why a tenancy record (a tenant's stay in one room) ended. */
public enum TenancyEndReason {
    /** The tenant moved to a different room and is still a tenant. */
    ROOM_MOVE,
    /** The tenant left (deactivated) or was taken off the room. */
    MOVE_OUT
}