package za.co.tms.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "expense")
@Schema(description = "A business expense (maintenance, bond payment, municipality bill, etc.)")
public class Expense {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Schema(description = "Date the expense was incurred or paid", example = "2026-03-15")
    @Column(nullable = false)
    private LocalDate expenseDate;

    @Column(precision = 12, scale = 2, nullable = false)
    @Schema(description = "Amount", example = "1850.50")
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ExpenseCategory category;

    @Schema(description = "What the expense was for / who was paid", example = "Plumber - leaking geyser")
    private String description;

    @Enumerated(EnumType.STRING)
    private PaymentMethod paymentMethod;

    @Schema(description = "Building the expense belongs to. Null means a general business expense")
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "property_id")
    private Property property;

    @Schema(description = "Flag for expenses that repeat regularly (bond, municipality). Informational only")
    private boolean recurring;

    @Column(length = 1000)
    private String notes;
}
