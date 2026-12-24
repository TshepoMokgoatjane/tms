package za.co.tms.exception;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import za.co.tms.domain.ErrorResponse;

import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@ControllerAdvice
public class GlobalExceptionHandler {

    // DB unique constraint on tenant.room_id — generated from Tenant.room @JoinColumn(unique = true).
    // The DataIntegrityViolationException handler matches on this name to surface a friendly message.
    private static final String ROOM_ID_UNIQUE_CONSTRAINT = "UK_2kx83dvllwy0s1byoy014018p";

    @ExceptionHandler(TenantNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleTenantNotFound(TenantNotFoundException ex) {
        ErrorResponse errorResponse = new ErrorResponse("TENANT_NOT_FOUND", ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponse);
    }

    @ExceptionHandler(InvalidLeasePeriodException.class)
    public ResponseEntity<ErrorResponse> handleInvalidLeasePeriod(InvalidLeasePeriodException ex) {
        ErrorResponse errorResponse = new ErrorResponse("INVALID_LEASE_PERIOD", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler(RoomAlreadyAssignedException.class)
    public ResponseEntity<ErrorResponse> handleRoomAlreadyAssigned(RoomAlreadyAssignedException ex) {
        log.warn("Room already assigned: {}", ex.getMessage());
        ErrorResponse errorResponse = new ErrorResponse("ROOM_ALREADY_ASSIGNED", ex.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(errorResponse);
    }

    @ExceptionHandler(InvalidPlannedMoveException.class)
    public ResponseEntity<ErrorResponse> handleInvalidPlannedMove(InvalidPlannedMoveException ex) {
        log.warn("Invalid planned move: {}", ex.getMessage());
        ErrorResponse errorResponse = new ErrorResponse("INVALID_PLANNED_MOVE", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }
    @ExceptionHandler(RoomNotAdvertisableException.class)
    public ResponseEntity<ErrorResponse> handleRoomNotAdvertisable(RoomNotAdvertisableException ex) {
        log.warn("Room not advertisable: {}", ex.getMessage());
        ErrorResponse errorResponse = new ErrorResponse("ROOM_NOT_ADVERTISABLE", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler(RoomNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleRoomNotFound(RoomNotFoundException ex) {
        ErrorResponse errorResponse = new ErrorResponse("ROOM_NOT_FOUND", ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(errorResponse);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        String cause = ex.getMostSpecificCause().getMessage();
        log.warn("Data integrity violation: {}", cause);

        String message = cause != null && cause.contains(ROOM_ID_UNIQUE_CONSTRAINT)
                ? "This room is already assigned to another tenant."
                : "The request could not be completed because it conflicts with existing data.";

        ErrorResponse errorResponse = new ErrorResponse("DATA_INTEGRITY_VIOLATION", message);
        return ResponseEntity.status(HttpStatus.CONFLICT).body(errorResponse);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneralException(Exception ex) {
        log.error("Unexpected error occurred", ex);
        ErrorResponse errorResponse = new ErrorResponse("INTERNAL_SERVER_ERROR", "An unexpected error occurred");
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorResponse);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationExceptions(MethodArgumentNotValidException ex) {
        Map<String, String> validationErrors = new HashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            validationErrors.put(error.getField(), error.getDefaultMessage());
        }

        // Log the field-level failures so validation 400s are diagnosable from server logs.
        log.warn("Validation failed: {}", validationErrors);

        ErrorResponse errorResponse = new ErrorResponse("VALIDATION_FAILED", "Validation failed", validationErrors);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, ConversionFailedException.class})
    public ResponseEntity<ErrorResponse> handleTypeMismatch(Exception ex) {
        ErrorResponse errorResponse = new ErrorResponse(
                "BAD_REQUEST",
                "Invalid request parameter format. Use ISO date-time (YYYY-MM-DDTHH:mm:ss)."
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler(DateTimeParseException.class)
    public ResponseEntity<ErrorResponse> handleDateTimeParse(DateTimeParseException ex) {
        ErrorResponse errorResponse = new ErrorResponse(
                "BAD_REQUEST",
                "Invalid date/time value. Expected ISO date-time (YYYY-MM-DDTHH:mm:ss)"
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParam(MissingServletRequestParameterException ex) {
        ErrorResponse errorResponse = new ErrorResponse(
                "BAD_REQUEST",
                "Missing required request parameter(s): " + ex.getParameterName()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorResponse);
    }
}