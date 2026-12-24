package za.co.tms.exception;

public class InvalidPlannedMoveException extends RuntimeException {
    public InvalidPlannedMoveException(String message) {
        super(message);
    }
}