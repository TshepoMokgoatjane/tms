package za.co.tms.domain;

public enum PlannedMoveType {
    /** The tenant leaves on the effective date and is deactivated. */
    MOVE_OUT,
    /** The tenant moves into the target room on the effective date (first move-in or a room change). */
    ROOM_MOVE
}