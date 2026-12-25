package za.co.tms.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import za.co.tms.dto.ExpenseDTO;
import za.co.tms.dto.ProfitSummaryDTO;
import za.co.tms.service.ExpenseService;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/** Admin-only (see JwtSecurityConfig): business expenses and the profit summary. */
@RestController
@RequestMapping("/api/expenses")
@Tag(name = "Expense Controller", description = "Endpoints for recording expenses and viewing profit")
public class ExpenseController {

    private final ExpenseService expenseService;

    @Autowired
    public ExpenseController(ExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @GetMapping("/all")
    @Operation(summary = "Get all expenses", description = "Returns all expenses, newest first")
    public ResponseEntity<List<ExpenseDTO>> getAll() {
        return ResponseEntity.ok(expenseService.findAll());
    }

    @PostMapping("/record")
    @Operation(summary = "Record an expense", description = "Records a new expense (backdated entries allowed)")
    public ResponseEntity<ExpenseDTO> record(@Valid @RequestBody ExpenseDTO dto) {
        return ResponseEntity.ok(expenseService.create(dto));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update an expense")
    public ResponseEntity<ExpenseDTO> update(@PathVariable Long id, @Valid @RequestBody ExpenseDTO dto) {
        return ResponseEntity.ok(expenseService.update(id, dto));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete an expense")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        expenseService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/profit-summary")
    @Operation(summary = "Profit summary",
            description = "Income vs expenses for the period, overall and per building. Defaults to the current year to date")
    public ResponseEntity<ProfitSummaryDTO> profitSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        LocalDate end = to != null ? to : LocalDate.now();
        LocalDate start = from != null ? from : end.withDayOfYear(1);
        if (start.isAfter(end)) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.ok(expenseService.getProfitSummary(start, end));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, String>> handleNotFound(NoSuchElementException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", ex.getMessage()));
    }
}
