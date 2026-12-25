package za.co.tms.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ProfitSummaryDTO {
    private LocalDate from;
    private LocalDate to;
    /** Totals for the whole business (all buildings plus unassigned items). */
    private Totals overall;
    /** One row per building, plus an "Unassigned" row when needed. */
    private List<PropertyProfit> byProperty;
    /** Expense totals per category for the whole business. */
    private Map<String, BigDecimal> expensesByCategory;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Totals {
        private BigDecimal income;
        private BigDecimal expenses;
        private BigDecimal profit;
        /** Profit as a percentage of income. Zero when there is no income. */
        private double marginPercent;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PropertyProfit {
        /** Null for the "Unassigned" row. */
        private Long propertyId;
        private String propertyAddress;
        private BigDecimal income;
        private BigDecimal expenses;
        private BigDecimal profit;
        private double marginPercent;
    }
}
