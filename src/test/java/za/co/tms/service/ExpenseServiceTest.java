package za.co.tms.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.tms.domain.Expense;
import za.co.tms.domain.ExpenseCategory;
import za.co.tms.domain.Payment;
import za.co.tms.domain.PaymentStatus;
import za.co.tms.domain.Property;
import za.co.tms.domain.Room;
import za.co.tms.domain.Tenant;
import za.co.tms.dto.ExpenseDTO;
import za.co.tms.dto.ProfitSummaryDTO;
import za.co.tms.repository.ExpenseRepository;
import za.co.tms.repository.PaymentRepository;
import za.co.tms.repository.PropertyRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExpenseServiceTest {

    private static final LocalDate FROM = LocalDate.of(2026, 1, 1);
    private static final LocalDate TO = LocalDate.of(2026, 12, 31);

    @Mock
    private ExpenseRepository expenseRepository;
    @Mock
    private PropertyRepository propertyRepository;
    @Mock
    private PaymentRepository paymentRepository;

    @InjectMocks
    private ExpenseService expenseService;

    private Property property(long id, String address) {
        Property p = new Property();
        p.setId(id);
        p.setStreetAddress(address);
        return p;
    }

    private Payment paymentFor(Property property, String amount) {
        Room room = new Room();
        room.setProperty(property);
        Tenant tenant = new Tenant();
        tenant.setRoom(room);
        Payment payment = new Payment();
        payment.setTenant(tenant);
        payment.setAmount(new BigDecimal(amount));
        payment.setPaymentStatus(PaymentStatus.PAID);
        return payment;
    }

    private Expense expense(Property property, ExpenseCategory category, String amount) {
        Expense e = new Expense();
        e.setProperty(property);
        e.setCategory(category);
        e.setAmount(new BigDecimal(amount));
        e.setExpenseDate(LocalDate.of(2026, 3, 1));
        return e;
    }

    private void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "expected " + expected + " but was " + actual);
    }

    @Test
    void getProfitSummary_splitsIncomeAndExpensesPerBuildingAndOverall() {
        Property a = property(1L, "57 Caledon Drive");
        Property b = property(2L, "12 Main Road");
        when(paymentRepository.findByPaymentDateBetweenAndPaymentStatus(any(), any(), any()))
                .thenReturn(List.of(paymentFor(a, "6000.00"), paymentFor(a, "6000.00"), paymentFor(b, "4000.00")));
        when(expenseRepository.findByExpenseDateBetween(FROM, TO)).thenReturn(List.of(
                expense(a, ExpenseCategory.MAINTENANCE, "2000.00"),
                expense(b, ExpenseCategory.MUNICIPALITY, "5000.00"),
                expense(null, ExpenseCategory.BOND_PAYMENT, "1000.00")));
        when(propertyRepository.findAllMetadata()).thenReturn(List.of(a, b));

        ProfitSummaryDTO summary = expenseService.getProfitSummary(FROM, TO);

        assertEquals(3, summary.getByProperty().size());
        ProfitSummaryDTO.PropertyProfit rowA = summary.getByProperty().get(0);
        assertMoney("12000.00", rowA.getIncome());
        assertMoney("2000.00", rowA.getExpenses());
        assertMoney("10000.00", rowA.getProfit());
        assertEquals(83.3, rowA.getMarginPercent());

        ProfitSummaryDTO.PropertyProfit rowB = summary.getByProperty().get(1);
        assertMoney("-1000.00", rowB.getProfit());

        ProfitSummaryDTO.PropertyProfit general = summary.getByProperty().get(2);
        assertNull(general.getPropertyId());
        assertMoney("1000.00", general.getExpenses());

        assertMoney("16000.00", summary.getOverall().getIncome());
        assertMoney("8000.00", summary.getOverall().getExpenses());
        assertMoney("8000.00", summary.getOverall().getProfit());
        assertEquals(50.0, summary.getOverall().getMarginPercent());

        assertMoney("2000.00", summary.getExpensesByCategory().get("MAINTENANCE"));
        assertMoney("5000.00", summary.getExpensesByCategory().get("MUNICIPALITY"));
        assertMoney("1000.00", summary.getExpensesByCategory().get("BOND_PAYMENT"));
    }

    @Test
    void getProfitSummary_incomeFromRoomWithoutPropertyIsUnassigned() {
        Property a = property(1L, "57 Caledon Drive");
        when(paymentRepository.findByPaymentDateBetweenAndPaymentStatus(any(), any(), any()))
                .thenReturn(List.of(paymentFor(null, "3000.00")));
        when(expenseRepository.findByExpenseDateBetween(FROM, TO)).thenReturn(List.of());
        when(propertyRepository.findAllMetadata()).thenReturn(List.of(a));

        ProfitSummaryDTO summary = expenseService.getProfitSummary(FROM, TO);

        assertEquals(2, summary.getByProperty().size());
        assertMoney("0", summary.getByProperty().get(0).getIncome());
        assertNull(summary.getByProperty().get(1).getPropertyId());
        assertMoney("3000.00", summary.getByProperty().get(1).getIncome());
        assertMoney("3000.00", summary.getOverall().getIncome());
    }

    @Test
    void getProfitSummary_withNoIncomeHasZeroMarginAndNoUnassignedRow() {
        Property a = property(1L, "57 Caledon Drive");
        when(paymentRepository.findByPaymentDateBetweenAndPaymentStatus(any(), any(), any())).thenReturn(List.of());
        when(expenseRepository.findByExpenseDateBetween(FROM, TO))
                .thenReturn(List.of(expense(a, ExpenseCategory.MAINTENANCE, "500.00")));
        when(propertyRepository.findAllMetadata()).thenReturn(List.of(a));

        ProfitSummaryDTO summary = expenseService.getProfitSummary(FROM, TO);

        assertEquals(1, summary.getByProperty().size());
        assertMoney("-500.00", summary.getOverall().getProfit());
        assertEquals(0.0, summary.getOverall().getMarginPercent());
    }

    @Test
    void create_linksPropertyWhenPropertyIdGiven() {
        Property a = property(1L, "57 Caledon Drive");
        when(propertyRepository.findById(1L)).thenReturn(Optional.of(a));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpenseDTO dto = new ExpenseDTO();
        dto.setExpenseDate(LocalDate.of(2026, 3, 1));
        dto.setAmount(new BigDecimal("1850.50"));
        dto.setCategory(ExpenseCategory.MAINTENANCE);
        dto.setPropertyId(1L);
        dto.setRecurring(true);

        ExpenseDTO saved = expenseService.create(dto);

        assertEquals(1L, saved.getPropertyId());
        assertEquals("57 Caledon Drive", saved.getPropertyAddress());
        assertTrue(saved.isRecurring());
    }

    @Test
    void create_withoutPropertyIdIsGeneralExpense() {
        when(expenseRepository.save(any(Expense.class))).thenAnswer(inv -> inv.getArgument(0));

        ExpenseDTO dto = new ExpenseDTO();
        dto.setExpenseDate(LocalDate.of(2026, 3, 1));
        dto.setAmount(new BigDecimal("900.00"));
        dto.setCategory(ExpenseCategory.BOND_PAYMENT);

        ExpenseDTO saved = expenseService.create(dto);

        assertNull(saved.getPropertyId());
        verify(propertyRepository, never()).findById(any());
    }

    @Test
    void create_withUnknownPropertyThrows() {
        when(propertyRepository.findById(99L)).thenReturn(Optional.empty());

        ExpenseDTO dto = new ExpenseDTO();
        dto.setPropertyId(99L);

        assertThrows(NoSuchElementException.class, () -> expenseService.create(dto));
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void update_unknownExpenseThrows() {
        when(expenseRepository.findById(5L)).thenReturn(Optional.empty());

        assertThrows(NoSuchElementException.class, () -> expenseService.update(5L, new ExpenseDTO()));
    }

    @Test
    void delete_unknownExpenseThrows() {
        when(expenseRepository.existsById(5L)).thenReturn(false);

        assertThrows(NoSuchElementException.class, () -> expenseService.delete(5L));
        verify(expenseRepository, never()).deleteById(any());
    }
}