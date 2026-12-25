package za.co.tms.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.tms.domain.Expense;
import za.co.tms.domain.Payment;
import za.co.tms.domain.PaymentStatus;
import za.co.tms.domain.Property;
import za.co.tms.domain.Room;
import za.co.tms.dto.ExpenseDTO;
import za.co.tms.dto.ProfitSummaryDTO;
import za.co.tms.repository.ExpenseRepository;
import za.co.tms.repository.PaymentRepository;
import za.co.tms.repository.PropertyRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@Service
public class ExpenseService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ExpenseService.class);
    private static final String UNASSIGNED_LABEL = "Unassigned / General";

    private final ExpenseRepository expenseRepository;
    private final PropertyRepository propertyRepository;
    private final PaymentRepository paymentRepository;

    @Autowired
    public ExpenseService(ExpenseRepository expenseRepository,
                          PropertyRepository propertyRepository,
                          PaymentRepository paymentRepository) {
        this.expenseRepository = expenseRepository;
        this.propertyRepository = propertyRepository;
        this.paymentRepository = paymentRepository;
    }

    @Transactional(readOnly = true)
    public List<ExpenseDTO> findAll() {
        return expenseRepository.findAllByOrderByExpenseDateDescIdDesc().stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public ExpenseDTO create(ExpenseDTO dto) {
        Expense expense = new Expense();
        apply(expense, dto);
        return toDto(expenseRepository.save(expense));
    }

    @Transactional
    public ExpenseDTO update(Long id, ExpenseDTO dto) {
        Expense expense = expenseRepository.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Expense " + id + " not found"));
        apply(expense, dto);
        return toDto(expenseRepository.save(expense));
    }

    @Transactional
    public void delete(Long id) {
        if (!expenseRepository.existsById(id)) {
            throw new NoSuchElementException("Expense " + id + " not found");
        }
        expenseRepository.deleteById(id);
    }

    /**
     * Cash-basis profit: income is PAID payments dated in the period, expenses are expenses dated in
     * the period. Income is attributed to a building through tenant -> room -> property.
     */
    @Transactional(readOnly = true)
    public ProfitSummaryDTO getProfitSummary(LocalDate from, LocalDate to) {
        LOGGER.info("Generating profit summary {} to {}", from, to);

        // Key: property id, or null for unassigned. LinkedHashMap permits a null key.
        Map<Long, BigDecimal> incomeByProperty = new LinkedHashMap<>();
        Map<Long, BigDecimal> expenseByProperty = new LinkedHashMap<>();
        Map<String, BigDecimal> expensesByCategory = new LinkedHashMap<>();

        List<Payment> payments = paymentRepository.findByPaymentDateBetweenAndPaymentStatus(
                from.atStartOfDay(), to.atTime(23, 59, 59), PaymentStatus.PAID);
        for (Payment p : payments) {
            if (p.getAmount() == null) {
                continue;
            }
            incomeByProperty.merge(propertyIdOf(p), p.getAmount(), BigDecimal::add);
        }

        for (Expense e : expenseRepository.findByExpenseDateBetween(from, to)) {
            Long propertyId = e.getProperty() != null ? e.getProperty().getId() : null;
            expenseByProperty.merge(propertyId, e.getAmount(), BigDecimal::add);
            expensesByCategory.merge(e.getCategory().name(), e.getAmount(), BigDecimal::add);
        }

        List<ProfitSummaryDTO.PropertyProfit> rows = new ArrayList<>();
        for (Property property : propertyRepository.findAllMetadata()) {
            rows.add(row(property.getId(), property.getStreetAddress(),
                    incomeByProperty.remove(property.getId()),
                    expenseByProperty.remove(property.getId())));
        }
        // Whatever is left (null key, or a deleted property) is shown as unassigned.
        BigDecimal leftoverIncome = incomeByProperty.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal leftoverExpenses = expenseByProperty.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (leftoverIncome.signum() != 0 || leftoverExpenses.signum() != 0) {
            rows.add(row(null, UNASSIGNED_LABEL, leftoverIncome, leftoverExpenses));
        }

        BigDecimal totalIncome = rows.stream().map(ProfitSummaryDTO.PropertyProfit::getIncome)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalExpenses = rows.stream().map(ProfitSummaryDTO.PropertyProfit::getExpenses)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal profit = totalIncome.subtract(totalExpenses);
        ProfitSummaryDTO.Totals overall = new ProfitSummaryDTO.Totals(
                totalIncome, totalExpenses, profit, margin(profit, totalIncome));

        return new ProfitSummaryDTO(from, to, overall, rows, expensesByCategory);
    }

    private Long propertyIdOf(Payment p) {
        if (p.getTenant() == null) {
            return null;
        }
        Room room = p.getTenant().getRoom();
        if (room == null || room.getProperty() == null) {
            return null;
        }
        return room.getProperty().getId();
    }

    private ProfitSummaryDTO.PropertyProfit row(Long id, String address, BigDecimal income, BigDecimal expenses) {
        BigDecimal i = income != null ? income : BigDecimal.ZERO;
        BigDecimal x = expenses != null ? expenses : BigDecimal.ZERO;
        BigDecimal profit = i.subtract(x);
        return new ProfitSummaryDTO.PropertyProfit(id, address, i, x, profit, margin(profit, i));
    }

    private double margin(BigDecimal profit, BigDecimal income) {
        if (income.signum() <= 0) {
            return 0;
        }
        return profit.multiply(BigDecimal.valueOf(100))
                .divide(income, 1, RoundingMode.HALF_UP).doubleValue();
    }

    private void apply(Expense expense, ExpenseDTO dto) {
        expense.setExpenseDate(dto.getExpenseDate());
        expense.setAmount(dto.getAmount());
        expense.setCategory(dto.getCategory());
        expense.setDescription(dto.getDescription());
        expense.setPaymentMethod(dto.getPaymentMethod());
        expense.setRecurring(dto.isRecurring());
        expense.setNotes(dto.getNotes());
        if (dto.getPropertyId() != null) {
            expense.setProperty(propertyRepository.findById(dto.getPropertyId())
                    .orElseThrow(() -> new NoSuchElementException("Property " + dto.getPropertyId() + " not found")));
        } else {
            expense.setProperty(null);
        }
    }

    private ExpenseDTO toDto(Expense e) {
        ExpenseDTO dto = new ExpenseDTO();
        dto.setId(e.getId());
        dto.setExpenseDate(e.getExpenseDate());
        dto.setAmount(e.getAmount());
        dto.setCategory(e.getCategory());
        dto.setDescription(e.getDescription());
        dto.setPaymentMethod(e.getPaymentMethod());
        dto.setRecurring(e.isRecurring());
        dto.setNotes(e.getNotes());
        if (e.getProperty() != null) {
            dto.setPropertyId(e.getProperty().getId());
            dto.setPropertyAddress(e.getProperty().getStreetAddress());
        }
        return dto;
    }
}
