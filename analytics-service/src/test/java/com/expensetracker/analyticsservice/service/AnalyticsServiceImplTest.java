package com.expensetracker.analyticsservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.expensetracker.analyticsservice.client.ExpenseServiceClient;
import com.expensetracker.analyticsservice.dto.CategoryBreakdownResponse;
import com.expensetracker.analyticsservice.dto.DownstreamExpenseResponse;
import com.expensetracker.analyticsservice.dto.ExpenseCategory;
import com.expensetracker.analyticsservice.dto.FinancialInsightInput;
import com.expensetracker.analyticsservice.dto.MonthlySummaryResponse;
import com.expensetracker.analyticsservice.dto.MonthlyTrendResponse;
import com.expensetracker.analyticsservice.dto.PreviousMonthComparison;
import com.expensetracker.analyticsservice.dto.SpendingDirection;
import com.expensetracker.analyticsservice.exception.BadGatewayException;
import com.expensetracker.analyticsservice.exception.InvalidRequestException;
import com.expensetracker.analyticsservice.exception.ServiceUnavailableException;
import com.expensetracker.analyticsservice.exception.UnprocessableEntityException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.Jwt;

@ExtendWith(MockitoExtension.class)
class AnalyticsServiceImplTest {

    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final Instant FIXED_INSTANT = Instant.parse("2026-03-15T12:00:00Z"); // Day 15 of March 2026
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

    @Mock
    private ExpenseServiceClient expenseServiceClient;

    private AnalyticsServiceImpl analyticsService;
    private Jwt jwt;

    @BeforeEach
    void setUp() {
        analyticsService = new AnalyticsServiceImpl(expenseServiceClient, FIXED_CLOCK);
        jwt = Jwt.withTokenValue("synthetic.jwt.token")
                .header("alg", "HS256")
                .subject(USER_ID.toString())
                .build();
    }

    private DownstreamExpenseResponse createExpense(BigDecimal amount, ExpenseCategory category, LocalDate date) {
        return new DownstreamExpenseResponse(
                UUID.randomUUID(),
                USER_ID,
                "Test Title",
                amount,
                category,
                "Description",
                date,
                LocalDateTime.now(ZoneOffset.UTC),
                LocalDateTime.now(ZoneOffset.UTC)
        );
    }

    // ---------------------------------------------------------
    // 1. Monthly Summary Tests
    // ---------------------------------------------------------

    @Test
    @DisplayName("Monthly Summary: Normal month with expenses and previous month comparison")
    void getMonthlySummary_normalMonthWithComparison() {
        YearMonth march = YearMonth.of(2026, 3);
        YearMonth feb = YearMonth.of(2026, 2);

        List<DownstreamExpenseResponse> marchExpenses = List.of(
                createExpense(new BigDecimal("1500.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 3, 5)),
                createExpense(new BigDecimal("1500.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 3, 10)),
                createExpense(new BigDecimal("1000.00"), ExpenseCategory.TRANSPORT, LocalDate.of(2026, 3, 12))
        );

        List<DownstreamExpenseResponse> febExpenses = List.of(
                createExpense(new BigDecimal("2000.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 2, 10))
        );

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(marchExpenses);
        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb)).thenReturn(febExpenses);

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, march);

        assertThat(summary.month()).isEqualTo("2026-03");
        assertThat(summary.currency()).isEqualTo("INR");
        assertThat(summary.totalExpenses()).isEqualByComparingTo(new BigDecimal("4000.00"));
        assertThat(summary.transactionCount()).isEqualTo(3);
        // Current month: March 2026, fixed date is 15th -> 4000.00 / 15 = 266.67
        assertThat(summary.averageDailySpending()).isEqualByComparingTo(new BigDecimal("266.67"));
        assertThat(summary.topCategory()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(summary.topCategoryAmount()).isEqualByComparingTo(new BigDecimal("3000.00"));

        PreviousMonthComparison prev = summary.previousMonthComparison();
        assertThat(prev.previousMonth()).isEqualTo("2026-02");
        assertThat(prev.previousMonthTotal()).isEqualByComparingTo(new BigDecimal("2000.00"));
        assertThat(prev.difference()).isEqualByComparingTo(new BigDecimal("2000.00"));
        // (2000 / 2000) * 100 = 100.00%
        assertThat(prev.percentageChange()).isEqualByComparingTo(new BigDecimal("100.00"));
        assertThat(prev.direction()).isEqualTo(SpendingDirection.INCREASED);

        verify(expenseServiceClient, times(1)).getUserExpensesForMonth(jwt, march);
        verify(expenseServiceClient, times(1)).getUserExpensesForMonth(jwt, feb);
    }

    @Test
    @DisplayName("Monthly Summary: Historical month divides daily spending by full days in month")
    void getMonthlySummary_historicalMonthDividesByTotalDaysInMonth() {
        YearMonth jan = YearMonth.of(2026, 1); // 31 days
        YearMonth dec = YearMonth.of(2025, 12);

        List<DownstreamExpenseResponse> janExpenses = List.of(
                createExpense(new BigDecimal("3100.00"), ExpenseCategory.BILLS, LocalDate.of(2026, 1, 15))
        );

        when(expenseServiceClient.getUserExpensesForMonth(jwt, jan)).thenReturn(janExpenses);
        when(expenseServiceClient.getUserExpensesForMonth(jwt, dec)).thenReturn(Collections.emptyList());

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, jan);

        assertThat(summary.totalExpenses()).isEqualByComparingTo(new BigDecimal("3100.00"));
        // 3100.00 / 31 = 100.00
        assertThat(summary.averageDailySpending()).isEqualByComparingTo(new BigDecimal("100.00"));
    }

    @Test
    @DisplayName("Monthly Summary: Leap-year February daily average divided by 29 days")
    void getMonthlySummary_leapYearFebruaryDailyAverage() {
        // Leap year: February 2024 has 29 days
        YearMonth leapFeb = YearMonth.of(2024, 2);
        YearMonth jan2024 = YearMonth.of(2024, 1);

        List<DownstreamExpenseResponse> febExpenses = List.of(
                createExpense(new BigDecimal("2900.00"), ExpenseCategory.FOOD, LocalDate.of(2024, 2, 10))
        );

        when(expenseServiceClient.getUserExpensesForMonth(jwt, leapFeb)).thenReturn(febExpenses);
        when(expenseServiceClient.getUserExpensesForMonth(jwt, jan2024)).thenReturn(Collections.emptyList());

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, leapFeb);

        assertThat(summary.totalExpenses()).isEqualByComparingTo(new BigDecimal("2900.00"));
        // 2900.00 / 29 = 100.00
        assertThat(summary.averageDailySpending()).isEqualByComparingTo(new BigDecimal("100.00"));
    }

    @Test
    @DisplayName("Monthly Summary: Empty current month returns zeroes and null top category")
    void getMonthlySummary_emptyMonthReturnsZeroes() {
        YearMonth march = YearMonth.of(2026, 3);
        YearMonth feb = YearMonth.of(2026, 2);

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(Collections.emptyList());
        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb)).thenReturn(Collections.emptyList());

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, march);

        assertThat(summary.totalExpenses()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(summary.transactionCount()).isEqualTo(0);
        assertThat(summary.averageDailySpending()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(summary.topCategory()).isNull();
        assertThat(summary.topCategoryAmount()).isEqualByComparingTo(BigDecimal.ZERO);

        PreviousMonthComparison prev = summary.previousMonthComparison();
        assertThat(prev.previousMonthTotal()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(prev.difference()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(prev.percentageChange()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(prev.direction()).isEqualTo(SpendingDirection.UNCHANGED);
    }

    @Test
    @DisplayName("Monthly Summary: Top category tie-breaking uses alphabetical category name order")
    void getMonthlySummary_topCategoryAlphabeticalTieBreaking() {
        YearMonth march = YearMonth.of(2026, 3);
        YearMonth feb = YearMonth.of(2026, 2);

        // FOOD and BILLS both have 500.00. 'BILLS' comes before 'FOOD' alphabetically.
        List<DownstreamExpenseResponse> marchExpenses = List.of(
                createExpense(new BigDecimal("500.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 3, 5)),
                createExpense(new BigDecimal("500.00"), ExpenseCategory.BILLS, LocalDate.of(2026, 3, 6))
        );

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(marchExpenses);
        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb)).thenReturn(Collections.emptyList());

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, march);

        assertThat(summary.topCategory()).isEqualTo(ExpenseCategory.BILLS);
        assertThat(summary.topCategoryAmount()).isEqualByComparingTo(new BigDecimal("500.00"));
    }

    @Test
    @DisplayName("Monthly Summary: Omitted month defaults to current month from clock")
    void getMonthlySummary_omittedMonthDefaultsToCurrentMonth() {
        YearMonth current = YearMonth.of(2026, 3);
        YearMonth prev = YearMonth.of(2026, 2);

        when(expenseServiceClient.getUserExpensesForMonth(jwt, current)).thenReturn(Collections.emptyList());
        when(expenseServiceClient.getUserExpensesForMonth(jwt, prev)).thenReturn(Collections.emptyList());

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, null);

        assertThat(summary.month()).isEqualTo("2026-03");
        verify(expenseServiceClient).getUserExpensesForMonth(jwt, current);
    }

    @Test
    @DisplayName("Monthly Summary: Future reporting month rejected without downstream call")
    void getMonthlySummary_futureMonthRejected() {
        YearMonth futureMonth = YearMonth.of(2026, 4);

        assertThatThrownBy(() -> analyticsService.getMonthlySummary(jwt, futureMonth))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Reporting month cannot be in the future");

        verifyNoInteractions(expenseServiceClient);
    }

    // ---------------------------------------------------------
    // 2. Previous Month Comparison Edge Cases
    // ---------------------------------------------------------

    @Test
    @DisplayName("Comparison: Decreased non-zero monthly spending")
    void getMonthlySummary_decreasedNonZeroSpending() {
        YearMonth march = YearMonth.of(2026, 3);
        YearMonth feb = YearMonth.of(2026, 2);

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(List.of(
                createExpense(new BigDecimal("1500.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 3, 5))
        ));
        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb)).thenReturn(List.of(
                createExpense(new BigDecimal("2000.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 2, 10))
        ));

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, march);
        PreviousMonthComparison prev = summary.previousMonthComparison();

        assertThat(prev.previousMonthTotal()).isEqualByComparingTo(new BigDecimal("2000.00"));
        assertThat(prev.difference()).isEqualByComparingTo(new BigDecimal("-500.00"));
        // (-500 / 2000) * 100 = -25.00%
        assertThat(prev.percentageChange()).isEqualByComparingTo(new BigDecimal("-25.00"));
        assertThat(prev.direction()).isEqualTo(SpendingDirection.DECREASED);
    }

    @Test
    @DisplayName("Comparison: Equal non-zero monthly spending (UNCHANGED, 0.00%)")
    void getMonthlySummary_equalNonZeroMonthlySpending() {
        YearMonth march = YearMonth.of(2026, 3);
        YearMonth feb = YearMonth.of(2026, 2);

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(List.of(
                createExpense(new BigDecimal("1000.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 3, 5))
        ));
        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb)).thenReturn(List.of(
                createExpense(new BigDecimal("1000.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 2, 10))
        ));

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, march);
        PreviousMonthComparison prev = summary.previousMonthComparison();

        assertThat(prev.difference()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(prev.percentageChange()).isEqualByComparingTo(new BigDecimal("0.00"));
        assertThat(prev.direction()).isEqualTo(SpendingDirection.UNCHANGED);
    }

    @Test
    @DisplayName("Comparison: December to January transition across year boundary")
    void getMonthlySummary_decemberToJanuaryComparison() {
        YearMonth jan2026 = YearMonth.of(2026, 1);
        YearMonth dec2025 = YearMonth.of(2025, 12);

        when(expenseServiceClient.getUserExpensesForMonth(jwt, jan2026)).thenReturn(List.of(
                createExpense(new BigDecimal("5000.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 1, 10))
        ));
        when(expenseServiceClient.getUserExpensesForMonth(jwt, dec2025)).thenReturn(List.of(
                createExpense(new BigDecimal("4000.00"), ExpenseCategory.FOOD, LocalDate.of(2025, 12, 15))
        ));

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, jan2026);
        PreviousMonthComparison prev = summary.previousMonthComparison();

        assertThat(prev.previousMonth()).isEqualTo("2025-12");
        assertThat(prev.previousMonthTotal()).isEqualByComparingTo(new BigDecimal("4000.00"));
        assertThat(prev.difference()).isEqualByComparingTo(new BigDecimal("1000.00"));
        // (1000 / 4000) * 100 = 25.00%
        assertThat(prev.percentageChange()).isEqualByComparingTo(new BigDecimal("25.00"));
        assertThat(prev.direction()).isEqualTo(SpendingDirection.INCREASED);
    }

    @Test
    @DisplayName("Comparison: Previous positive, current zero -> -100.00% DECREASED")
    void getMonthlySummary_prevPositiveCurrentZero_minusHundredPercent() {
        YearMonth march = YearMonth.of(2026, 3);
        YearMonth feb = YearMonth.of(2026, 2);

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(Collections.emptyList());
        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb)).thenReturn(List.of(
                createExpense(new BigDecimal("1000.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 2, 10))
        ));

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, march);
        PreviousMonthComparison prev = summary.previousMonthComparison();

        assertThat(prev.previousMonthTotal()).isEqualByComparingTo(new BigDecimal("1000.00"));
        assertThat(prev.difference()).isEqualByComparingTo(new BigDecimal("-1000.00"));
        assertThat(prev.percentageChange()).isEqualByComparingTo(new BigDecimal("-100.00"));
        assertThat(prev.direction()).isEqualTo(SpendingDirection.DECREASED);
    }

    @Test
    @DisplayName("Comparison: Previous zero, current positive -> null percentageChange INCREASED")
    void getMonthlySummary_prevZeroCurrentPositive_nullPercentageChange() {
        YearMonth march = YearMonth.of(2026, 3);
        YearMonth feb = YearMonth.of(2026, 2);

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(List.of(
                createExpense(new BigDecimal("500.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 3, 10))
        ));
        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb)).thenReturn(Collections.emptyList());

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, march);
        PreviousMonthComparison prev = summary.previousMonthComparison();

        assertThat(prev.previousMonthTotal()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(prev.difference()).isEqualByComparingTo(new BigDecimal("500.00"));
        assertThat(prev.percentageChange()).isNull();
        assertThat(prev.direction()).isEqualTo(SpendingDirection.INCREASED);
    }

    // ---------------------------------------------------------
    // 3. Financial Accuracy & Precision Tests
    // ---------------------------------------------------------

    @Test
    @DisplayName("Financial precision: Exact decimal addition (100.10 + 50.20 = 150.30)")
    void getMonthlySummary_exactDecimalAddition() {
        YearMonth march = YearMonth.of(2026, 3);
        YearMonth feb = YearMonth.of(2026, 2);

        List<DownstreamExpenseResponse> expenses = List.of(
                createExpense(new BigDecimal("100.10"), ExpenseCategory.FOOD, LocalDate.of(2026, 3, 1)),
                createExpense(new BigDecimal("50.20"), ExpenseCategory.TRANSPORT, LocalDate.of(2026, 3, 2))
        );

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(expenses);
        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb)).thenReturn(Collections.emptyList());

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, march);
        assertThat(summary.totalExpenses()).isEqualByComparingTo(new BigDecimal("150.30"));
    }

    @Test
    @DisplayName("Financial precision: Aggregate amount exceeding individual DECIMAL(12,2) limit supported")
    void getMonthlySummary_aggregateExceedingIndividualExpenseLimit() {
        YearMonth march = YearMonth.of(2026, 3);
        YearMonth feb = YearMonth.of(2026, 2);

        // Two expenses each near maximum single expense limit
        List<DownstreamExpenseResponse> expenses = List.of(
                createExpense(new BigDecimal("9000000000.00"), ExpenseCategory.SHOPPING, LocalDate.of(2026, 3, 1)),
                createExpense(new BigDecimal("9000000000.00"), ExpenseCategory.SHOPPING, LocalDate.of(2026, 3, 2))
        );

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(expenses);
        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb)).thenReturn(Collections.emptyList());

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, march);
        // 18000000000.00 exceeds 9999999999.99
        assertThat(summary.totalExpenses()).isEqualByComparingTo(new BigDecimal("18000000000.00"));
    }

    @Test
    @DisplayName("Financial precision: Percentage change rounded to two decimal places with HALF_UP")
    void getMonthlySummary_percentageChangeHalfUpRounding() {
        YearMonth march = YearMonth.of(2026, 3);
        YearMonth feb = YearMonth.of(2026, 2);

        // Prev = 300.00, Current = 400.00 -> Diff = 100.00 -> (100 / 300) * 100 = 33.33333... -> 33.33
        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(List.of(
                createExpense(new BigDecimal("400.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 3, 1))
        ));
        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb)).thenReturn(List.of(
                createExpense(new BigDecimal("300.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 2, 1))
        ));

        MonthlySummaryResponse summary = analyticsService.getMonthlySummary(jwt, march);
        assertThat(summary.previousMonthComparison().percentageChange()).isEqualByComparingTo(new BigDecimal("33.33"));
    }

    // ---------------------------------------------------------
    // 4. Category Breakdown Tests
    // ---------------------------------------------------------

    @Test
    @DisplayName("Category Breakdown: Aggregates sums, counts, and calculates exact percentages")
    void getCategoryBreakdown_aggregatesAndCalculatesPercentages() {
        YearMonth march = YearMonth.of(2026, 3);

        List<DownstreamExpenseResponse> expenses = List.of(
                createExpense(new BigDecimal("600.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 3, 1)),
                createExpense(new BigDecimal("400.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 3, 2)),
                createExpense(new BigDecimal("500.00"), ExpenseCategory.TRANSPORT, LocalDate.of(2026, 3, 3)),
                createExpense(new BigDecimal("500.00"), ExpenseCategory.BILLS, LocalDate.of(2026, 3, 4))
        );
        // Total = 2000.00. FOOD = 1000 (50%), TRANSPORT = 500 (25%), BILLS = 500 (25%)

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(expenses);

        List<CategoryBreakdownResponse> breakdown = analyticsService.getCategoryBreakdown(jwt, march);

        assertThat(breakdown).hasSize(3);
        // Sorted descending by amount, then alphabetical: FOOD, BILLS, TRANSPORT
        assertThat(breakdown.get(0).category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(breakdown.get(0).totalAmount()).isEqualByComparingTo(new BigDecimal("1000.00"));
        assertThat(breakdown.get(0).transactionCount()).isEqualTo(2);
        assertThat(breakdown.get(0).percentage()).isEqualByComparingTo(new BigDecimal("50.00"));

        assertThat(breakdown.get(1).category()).isEqualTo(ExpenseCategory.BILLS);
        assertThat(breakdown.get(1).totalAmount()).isEqualByComparingTo(new BigDecimal("500.00"));
        assertThat(breakdown.get(1).transactionCount()).isEqualTo(1);
        assertThat(breakdown.get(1).percentage()).isEqualByComparingTo(new BigDecimal("25.00"));

        assertThat(breakdown.get(2).category()).isEqualTo(ExpenseCategory.TRANSPORT);
        assertThat(breakdown.get(2).totalAmount()).isEqualByComparingTo(new BigDecimal("500.00"));
        assertThat(breakdown.get(2).transactionCount()).isEqualTo(1);
        assertThat(breakdown.get(2).percentage()).isEqualByComparingTo(new BigDecimal("25.00"));
    }

    @Test
    @DisplayName("Category Breakdown: Empty month returns empty list")
    void getCategoryBreakdown_emptyMonth_returnsEmptyList() {
        YearMonth march = YearMonth.of(2026, 3);
        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(Collections.emptyList());

        List<CategoryBreakdownResponse> breakdown = analyticsService.getCategoryBreakdown(jwt, march);
        assertThat(breakdown).isEmpty();
    }

    // ---------------------------------------------------------
    // 5. Top Categories Tests & Limit Boundaries
    // ---------------------------------------------------------

    @Test
    @DisplayName("Top Categories: Limits returned results according to limit parameter")
    void getTopCategories_limitsResults() {
        YearMonth march = YearMonth.of(2026, 3);

        List<DownstreamExpenseResponse> expenses = List.of(
                createExpense(new BigDecimal("1000.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 3, 1)),
                createExpense(new BigDecimal("800.00"), ExpenseCategory.SHOPPING, LocalDate.of(2026, 3, 2)),
                createExpense(new BigDecimal("600.00"), ExpenseCategory.BILLS, LocalDate.of(2026, 3, 3)),
                createExpense(new BigDecimal("400.00"), ExpenseCategory.TRANSPORT, LocalDate.of(2026, 3, 4))
        );

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(expenses);

        List<CategoryBreakdownResponse> top2 = analyticsService.getTopCategories(jwt, march, 2);
        assertThat(top2).hasSize(2);
        assertThat(top2.get(0).category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(top2.get(1).category()).isEqualTo(ExpenseCategory.SHOPPING);

        // Default limit is 5
        List<CategoryBreakdownResponse> defaultTop = analyticsService.getTopCategories(jwt, march, null);
        assertThat(defaultTop).hasSize(4);
    }

    @Test
    @DisplayName("Top Categories: Limit boundaries (1 accepted, 10 accepted, 0 and 11 rejected)")
    void getTopCategories_boundaryLimits() {
        YearMonth march = YearMonth.of(2026, 3);

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(Collections.emptyList());

        // Valid: 1 and 10
        assertThat(analyticsService.getTopCategories(jwt, march, 1)).isEmpty();
        assertThat(analyticsService.getTopCategories(jwt, march, 10)).isEmpty();

        // Invalid: < 1
        assertThatThrownBy(() -> analyticsService.getTopCategories(jwt, march, 0))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Limit must be between 1 and 10");

        // Invalid: > 10
        assertThatThrownBy(() -> analyticsService.getTopCategories(jwt, march, 11))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Limit must be between 1 and 10");
    }

    // ---------------------------------------------------------
    // 6. Monthly Trends Tests & Boundaries
    // ---------------------------------------------------------

    @Test
    @DisplayName("Monthly Trends: Returns consecutive chronological trend entries across year boundary")
    void getMonthlyTrends_returnsChronologicalEntriesAcrossYearBoundary() {
        // Clock is at 2026-03-15. Months = 4: Dec 2025, Jan 2026, Feb 2026, Mar 2026
        YearMonth dec2025 = YearMonth.of(2025, 12);
        YearMonth jan2026 = YearMonth.of(2026, 1);
        YearMonth feb2026 = YearMonth.of(2026, 2);
        YearMonth mar2026 = YearMonth.of(2026, 3);

        when(expenseServiceClient.getUserExpensesForMonth(jwt, dec2025)).thenReturn(List.of(
                createExpense(new BigDecimal("500.00"), ExpenseCategory.FOOD, LocalDate.of(2025, 12, 10))
        ));
        when(expenseServiceClient.getUserExpensesForMonth(jwt, jan2026)).thenReturn(Collections.emptyList());
        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb2026)).thenReturn(Collections.emptyList());
        when(expenseServiceClient.getUserExpensesForMonth(jwt, mar2026)).thenReturn(List.of(
                createExpense(new BigDecimal("250.00"), ExpenseCategory.BILLS, LocalDate.of(2026, 3, 5)),
                createExpense(new BigDecimal("50.00"), ExpenseCategory.TRANSPORT, LocalDate.of(2026, 3, 12))
        ));

        List<MonthlyTrendResponse> trends = analyticsService.getMonthlyTrends(jwt, 4);

        assertThat(trends).hasSize(4);
        assertThat(trends.get(0).month()).isEqualTo("2025-12");
        assertThat(trends.get(0).totalAmount()).isEqualByComparingTo(new BigDecimal("500.00"));
        assertThat(trends.get(0).transactionCount()).isEqualTo(1);

        assertThat(trends.get(1).month()).isEqualTo("2026-01");
        assertThat(trends.get(1).totalAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(trends.get(1).transactionCount()).isEqualTo(0);

        assertThat(trends.get(2).month()).isEqualTo("2026-02");
        assertThat(trends.get(2).totalAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(trends.get(2).transactionCount()).isEqualTo(0);

        assertThat(trends.get(3).month()).isEqualTo("2026-03");
        assertThat(trends.get(3).totalAmount()).isEqualByComparingTo(new BigDecimal("300.00"));
        assertThat(trends.get(3).transactionCount()).isEqualTo(2);

        // Verify downstream called with original JWT and exact months in order
        verify(expenseServiceClient).getUserExpensesForMonth(jwt, dec2025);
        verify(expenseServiceClient).getUserExpensesForMonth(jwt, jan2026);
        verify(expenseServiceClient).getUserExpensesForMonth(jwt, feb2026);
        verify(expenseServiceClient).getUserExpensesForMonth(jwt, mar2026);
    }

    @Test
    @DisplayName("Monthly Trends: Default months parameter is 6")
    void getMonthlyTrends_defaultMonthsIsSix() {
        for (int i = 5; i >= 0; i--) {
            YearMonth m = YearMonth.of(2026, 3).minusMonths(i);
            when(expenseServiceClient.getUserExpensesForMonth(jwt, m)).thenReturn(Collections.emptyList());
        }

        List<MonthlyTrendResponse> trends = analyticsService.getMonthlyTrends(jwt, null);

        assertThat(trends).hasSize(6);
        assertThat(trends.get(0).month()).isEqualTo("2025-10");
        assertThat(trends.get(5).month()).isEqualTo("2026-03");
    }

    @Test
    @DisplayName("Monthly Trends: Boundaries 1 and 12 accepted, 0 and 13 rejected")
    void getMonthlyTrends_boundaryMonths() {
        when(expenseServiceClient.getUserExpensesForMonth(eq(jwt), any(YearMonth.class)))
                .thenReturn(Collections.emptyList());

        // Boundary 1 accepted
        assertThat(analyticsService.getMonthlyTrends(jwt, 1)).hasSize(1);

        // Boundary 12 accepted
        assertThat(analyticsService.getMonthlyTrends(jwt, 12)).hasSize(12);

        // Out of bounds: 0
        assertThatThrownBy(() -> analyticsService.getMonthlyTrends(jwt, 0))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("between 1 and 12");

        // Out of bounds: 13
        assertThatThrownBy(() -> analyticsService.getMonthlyTrends(jwt, 13))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("between 1 and 12");
    }

    // ---------------------------------------------------------
    // 7. Failure Handling & Downstream Error Propagation
    // ---------------------------------------------------------

    @Test
    @DisplayName("Failure handling: BadGatewayException from client propagates without swallow")
    void getMonthlySummary_badGatewayExceptionPropagates() {
        YearMonth march = YearMonth.of(2026, 3);
        when(expenseServiceClient.getUserExpensesForMonth(jwt, march))
                .thenThrow(new BadGatewayException("Downstream Expense Service returned client error status 403"));

        assertThatThrownBy(() -> analyticsService.getMonthlySummary(jwt, march))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("status 403");
    }

    @Test
    @DisplayName("Failure handling: ServiceUnavailableException from client propagates without swallow")
    void getCategoryBreakdown_serviceUnavailableExceptionPropagates() {
        YearMonth march = YearMonth.of(2026, 3);
        when(expenseServiceClient.getUserExpensesForMonth(jwt, march))
                .thenThrow(new ServiceUnavailableException("Downstream Expense Service network failure"));

        assertThatThrownBy(() -> analyticsService.getCategoryBreakdown(jwt, march))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("network failure");
    }

    @Test
    @DisplayName("Failure handling: Failure during trend iteration throws immediately and does not return partial result")
    void getMonthlyTrends_failureDuringIterationThrowsImmediately() {
        YearMonth jan = YearMonth.of(2026, 1);
        YearMonth feb = YearMonth.of(2026, 2);

        when(expenseServiceClient.getUserExpensesForMonth(jwt, jan)).thenReturn(Collections.emptyList());
        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb))
                .thenThrow(new ServiceUnavailableException("Timeout on month 2"));

        assertThatThrownBy(() -> analyticsService.getMonthlyTrends(jwt, 3))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("Timeout on month 2");
    }

    // ---------------------------------------------------------
    // 8. Financial Snapshot Tests (Day 3E Regression)
    // ---------------------------------------------------------

    @Test
    @DisplayName("Financial Snapshot: Matches deterministic summary and category breakdown exactly")
    void buildFinancialSnapshot_matchesDeterministicSummaryAndBreakdown() {
        YearMonth march = YearMonth.of(2026, 3);
        YearMonth feb = YearMonth.of(2026, 2);

        List<DownstreamExpenseResponse> marchExpenses = List.of(
                createExpense(new BigDecimal("1500.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 3, 5)),
                createExpense(new BigDecimal("1500.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 3, 10)),
                createExpense(new BigDecimal("1000.00"), ExpenseCategory.TRANSPORT, LocalDate.of(2026, 3, 12))
        );
        List<DownstreamExpenseResponse> febExpenses = List.of(
                createExpense(new BigDecimal("2000.00"), ExpenseCategory.FOOD, LocalDate.of(2026, 2, 10))
        );

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(marchExpenses);
        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb)).thenReturn(febExpenses);

        FinancialInsightInput snapshot = analyticsService.buildFinancialSnapshot(jwt, march);

        // Deterministic comparisons:
        // Total: 4000.00, count: 3, daily average: 4000.00 / 15 = 266.67 (March 15 UTC)
        assertThat(snapshot.month()).isEqualTo("2026-03");
        assertThat(snapshot.currency()).isEqualTo("INR");
        assertThat(snapshot.totalExpenses()).isEqualByComparingTo("4000.00");
        assertThat(snapshot.transactionCount()).isEqualTo(3);
        assertThat(snapshot.averageDailySpending()).isEqualByComparingTo("266.67");
        assertThat(snapshot.topCategory()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(snapshot.topCategoryAmount()).isEqualByComparingTo("3000.00");

        // Category breakdown: 2 categories, FOOD 75%, TRANSPORT 25%
        assertThat(snapshot.categoryBreakdown()).hasSize(2);
        assertThat(snapshot.categoryBreakdown().get(0).category()).isEqualTo(ExpenseCategory.FOOD);
        assertThat(snapshot.categoryBreakdown().get(0).percentage()).isEqualByComparingTo("75.00");
        assertThat(snapshot.categoryBreakdown().get(1).category()).isEqualTo(ExpenseCategory.TRANSPORT);
        assertThat(snapshot.categoryBreakdown().get(1).percentage()).isEqualByComparingTo("25.00");

        // Previous month comparison
        assertThat(snapshot.previousMonth()).isEqualTo("2026-02");
        assertThat(snapshot.previousMonthTotal()).isEqualByComparingTo("2000.00");
        assertThat(snapshot.difference()).isEqualByComparingTo("2000.00");
        assertThat(snapshot.percentageChange()).isEqualByComparingTo("100.00");
        assertThat(snapshot.spendingDirection()).isEqualTo(SpendingDirection.INCREASED);

        // Elapsed / incomplete month check: March 2026 is current month
        assertThat(snapshot.isIncompleteMonth()).isTrue();

        // Verify downstream called once for current and once for previous month
        verify(expenseServiceClient, times(1)).getUserExpensesForMonth(jwt, march);
        verify(expenseServiceClient, times(1)).getUserExpensesForMonth(jwt, feb);
    }

    @Test
    @DisplayName("Financial Snapshot: Historical month uses full calendar days and incomplete flag is false")
    void buildFinancialSnapshot_historicalMonth_usesFullDaysAndIncompleteFalse() {
        // February 2024 is a leap year with 29 days
        YearMonth feb2024 = YearMonth.of(2024, 2);
        YearMonth jan2024 = YearMonth.of(2024, 1);

        List<DownstreamExpenseResponse> febExpenses = List.of(
                createExpense(new BigDecimal("2900.00"), ExpenseCategory.FOOD, LocalDate.of(2024, 2, 14))
        );

        when(expenseServiceClient.getUserExpensesForMonth(jwt, feb2024)).thenReturn(febExpenses);
        when(expenseServiceClient.getUserExpensesForMonth(jwt, jan2024)).thenReturn(Collections.emptyList());

        FinancialInsightInput snapshot = analyticsService.buildFinancialSnapshot(jwt, feb2024);

        // 2900.00 / 29 days = 100.00
        assertThat(snapshot.averageDailySpending()).isEqualByComparingTo("100.00");
        assertThat(snapshot.isIncompleteMonth()).isFalse();
    }

    @Test
    @DisplayName("Financial Snapshot: Empty current month throws 422 before retrieving previous month")
    void buildFinancialSnapshot_emptyExpenses_throws422BeforePreviousMonthRetrieval() {
        YearMonth march = YearMonth.of(2026, 3);
        YearMonth feb = YearMonth.of(2026, 2);

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(Collections.emptyList());

        assertThatThrownBy(() -> analyticsService.buildFinancialSnapshot(jwt, march))
                .isInstanceOf(UnprocessableEntityException.class)
                .hasMessageContaining("no expenses recorded for month 2026-03");

        // Previous month must never be fetched when current month has no expenses
        verify(expenseServiceClient, times(1)).getUserExpensesForMonth(jwt, march);
        verify(expenseServiceClient, never()).getUserExpensesForMonth(eq(jwt), eq(feb));
    }

    @Test
    @DisplayName("Financial Snapshot: Zero total expenses throws 422")
    void buildFinancialSnapshot_zeroTotalExpenses_throws422() {
        YearMonth march = YearMonth.of(2026, 3);
        YearMonth feb = YearMonth.of(2026, 2);

        List<DownstreamExpenseResponse> zeroExpenses = List.of(
                createExpense(BigDecimal.ZERO, ExpenseCategory.FOOD, LocalDate.of(2026, 3, 1))
        );

        when(expenseServiceClient.getUserExpensesForMonth(jwt, march)).thenReturn(zeroExpenses);

        assertThatThrownBy(() -> analyticsService.buildFinancialSnapshot(jwt, march))
                .isInstanceOf(UnprocessableEntityException.class)
                .hasMessageContaining("no expenses recorded for month 2026-03");

        verify(expenseServiceClient, never()).getUserExpensesForMonth(eq(jwt), eq(feb));
    }

    @Test
    @DisplayName("Financial Snapshot: Omitted month resolves to current UTC month")
    void buildFinancialSnapshot_omittedMonth_resolvesToCurrentMonth() {
        YearMonth currentMonth = YearMonth.of(2026, 3);
        YearMonth prevMonth = YearMonth.of(2026, 2);

        List<DownstreamExpenseResponse> expenses = List.of(
                createExpense(new BigDecimal("100.00"), ExpenseCategory.BILLS, LocalDate.of(2026, 3, 1))
        );

        when(expenseServiceClient.getUserExpensesForMonth(jwt, currentMonth)).thenReturn(expenses);
        when(expenseServiceClient.getUserExpensesForMonth(jwt, prevMonth)).thenReturn(Collections.emptyList());

        FinancialInsightInput snapshot = analyticsService.buildFinancialSnapshot(jwt, null);

        assertThat(snapshot.month()).isEqualTo("2026-03");
        verify(expenseServiceClient).getUserExpensesForMonth(jwt, currentMonth);
    }
}
