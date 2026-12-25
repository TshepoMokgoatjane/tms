package za.co.tms.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import za.co.tms.dto.ProfitSummaryDTO;
import za.co.tms.service.ExpenseService;

import java.time.LocalDate;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExpenseControllerTest {

    @Mock
    private ExpenseService expenseService;

    @InjectMocks
    private ExpenseController expenseController;

    @Test
    void profitSummary_rejectsStartAfterEnd() {
        ResponseEntity<ProfitSummaryDTO> response = expenseController.profitSummary(
                LocalDate.of(2026, 6, 1), LocalDate.of(2026, 5, 1));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verify(expenseService, never()).getProfitSummary(any(), any());
    }

    @Test
    void profitSummary_defaultsToYearToDate() {
        ProfitSummaryDTO dto = new ProfitSummaryDTO();
        LocalDate startOfYear = LocalDate.now().withDayOfYear(1);
        when(expenseService.getProfitSummary(startOfYear, LocalDate.now())).thenReturn(dto);

        ResponseEntity<ProfitSummaryDTO> response = expenseController.profitSummary(null, null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(dto, response.getBody());
    }

    @Test
    void handleNotFound_returns404() {
        ResponseEntity<?> response = expenseController.handleNotFound(new NoSuchElementException("Expense 5 not found"));

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
    }
}