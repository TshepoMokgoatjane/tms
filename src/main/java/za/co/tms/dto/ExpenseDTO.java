package za.co.tms.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import za.co.tms.domain.ExpenseCategory;
import za.co.tms.domain.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ExpenseDTO {
    private Long id;

    @NotNull(message = "Expense date is required")
    private LocalDate expenseDate;

    @NotNull(message = "Amount is required")
    @DecimalMin(value = "0.01", message = "Amount must be greater than zero")
    private BigDecimal amount;

    @NotNull(message = "Category is required")
    private ExpenseCategory category;

    @Size(max = 255, message = "Description is too long")
    private String description;

    private PaymentMethod paymentMethod;

    /** Null means a general (business-wide) expense. */
    private Long propertyId;

    /** Read-only, filled when returning an expense. */
    private String propertyAddress;

    private boolean recurring;

    @Size(max = 1000, message = "Notes are too long")
    private String notes;
}
