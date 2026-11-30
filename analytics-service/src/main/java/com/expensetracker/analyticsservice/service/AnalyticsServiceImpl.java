package com.expensetracker.analyticsservice.service;

import com.expensetracker.analyticsservice.client.ExpenseServiceClient;
import com.expensetracker.analyticsservice.dto.CategoryBreakdownResponse;
import com.expensetracker.analyticsservice.dto.DownstreamExpenseResponse;
import com.expensetracker.analyticsservice.dto.ExpenseCategory;
import com.expensetracker.analyticsservice.dto.FinancialInsightInput;
import com.expensetracker.analyticsservice.dto.MonthlySummaryResponse;
import com.expensetracker.analyticsservice.dto.MonthlyTrendResponse;
import com.expensetracker.analyticsservice.dto.PreviousMonthComparison;
import com.expensetracker.analyticsservice.dto.SpendingDirection;
import com.expensetracker.analyticsservice.exception.InvalidRequestException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class AnalyticsServiceImpl implements AnalyticsService {

    private static final String CURRENCY_INR = "INR";
    private static final BigDecimal ZERO_MONEY = new BigDecimal("0.00");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal NEGATIVE_HUNDRED_PERCENT = new BigDecimal("-100.00");

    private final ExpenseServiceClient expenseServiceClient;
    private final Clock clock;

    @Autowired
    public AnalyticsServiceImpl(ExpenseServiceClient expenseServiceClient, Clock clock) {
        this.expenseServiceClient = expenseServiceClient;
        this.clock = clock;
    }

    @Override
    public MonthlySummaryResponse getMonthlySummary(Jwt jwt, YearMonth monthParam) {
        YearMonth targetMonth = resolveAndValidateMonth(monthParam);
        YearMonth prevMonth = targetMonth.minusMonths(1);

        List<DownstreamExpenseResponse> currentExpenses = expenseServiceClient.getUserExpensesForMonth(jwt, targetMonth);
        List<DownstreamExpenseResponse> prevExpenses = expenseServiceClient.getUserExpensesForMonth(jwt, prevMonth);

        BigDecimal totalExpenses = calculateTotalAmount(currentExpenses);
        int transactionCount = currentExpenses.size();

        BigDecimal averageDailySpending = calculateAverageDailySpending(totalExpenses, targetMonth);

        Map<ExpenseCategory, CategoryStats> categoryMap = aggregateCategoryStats(currentExpenses, totalExpenses);
        TopCategoryInfo topCategoryInfo = determineTopCategory(categoryMap);

        PreviousMonthComparison prevComparison = calculatePreviousMonthComparison(
                totalExpenses,
                calculateTotalAmount(prevExpenses),
                prevMonth
        );

        return new MonthlySummaryResponse(
                targetMonth.toString(),
                CURRENCY_INR,
                totalExpenses,
                transactionCount,
                averageDailySpending,
                topCategoryInfo.category(),
                topCategoryInfo.amount(),
                prevComparison
        );
    }

    @Override
    public List<CategoryBreakdownResponse> getCategoryBreakdown(Jwt jwt, YearMonth monthParam) {
        YearMonth targetMonth = resolveAndValidateMonth(monthParam);
        List<DownstreamExpenseResponse> expenses = expenseServiceClient.getUserExpensesForMonth(jwt, targetMonth);
        BigDecimal totalExpenses = calculateTotalAmount(expenses);
        Map<ExpenseCategory, CategoryStats> categoryMap = aggregateCategoryStats(expenses, totalExpenses);

        List<CategoryBreakdownResponse> result = new ArrayList<>();
        for (Map.Entry<ExpenseCategory, CategoryStats> entry : categoryMap.entrySet()) {
            CategoryStats stats = entry.getValue();
            result.add(new CategoryBreakdownResponse(
                    entry.getKey(),
                    stats.totalAmount(),
                    stats.transactionCount(),
                    stats.percentage()
            ));
        }

        result.sort(Comparator
                .comparing(CategoryBreakdownResponse::totalAmount, Comparator.reverseOrder())
                .thenComparing(item -> item.category().name())
        );

        return result;
    }

    @Override
    public List<CategoryBreakdownResponse> getTopCategories(Jwt jwt, YearMonth monthParam, Integer limitParam) {
        int limit = parseLimit(limitParam);
        List<CategoryBreakdownResponse> breakdown = getCategoryBreakdown(jwt, monthParam);
        if (breakdown.size() <= limit) {
            return breakdown;
        }
        return breakdown.subList(0, limit);
    }

    @Override
    public List<MonthlyTrendResponse> getMonthlyTrends(Jwt jwt, Integer monthsParam) {
        int monthsCount = parseMonthsCount(monthsParam);
        LocalDate today = LocalDate.now(clock);
        YearMonth currentYearMonth = YearMonth.from(today);

        List<YearMonth> targetMonths = new ArrayList<>();
        for (int i = monthsCount - 1; i >= 0; i--) {
            targetMonths.add(currentYearMonth.minusMonths(i));
        }

        List<MonthlyTrendResponse> trends = new ArrayList<>();
        for (YearMonth targetMonth : targetMonths) {
            List<DownstreamExpenseResponse> expenses = expenseServiceClient.getUserExpensesForMonth(jwt, targetMonth);
            BigDecimal totalAmount = calculateTotalAmount(expenses);
            int count = expenses.size();
            trends.add(new MonthlyTrendResponse(
                    targetMonth.toString(),
                    totalAmount,
                    count
            ));
        }

        return trends;
    }

    @Override
    public FinancialInsightInput buildFinancialSnapshot(Jwt jwt, YearMonth monthParam) {
        YearMonth targetMonth = resolveAndValidateMonth(monthParam);
        List<DownstreamExpenseResponse> currentExpenses = expenseServiceClient.getUserExpensesForMonth(jwt, targetMonth);

        BigDecimal totalExpenses = calculateTotalAmount(currentExpenses);
        int transactionCount = currentExpenses.size();

        if (transactionCount == 0 || totalExpenses.compareTo(BigDecimal.ZERO) == 0) {
            throw new com.expensetracker.analyticsservice.exception.UnprocessableEntityException(
                    "Cannot generate AI insight: no expenses recorded for month " + targetMonth
            );
        }

        YearMonth prevMonth = targetMonth.minusMonths(1);
        List<DownstreamExpenseResponse> prevExpenses = expenseServiceClient.getUserExpensesForMonth(jwt, prevMonth);

        BigDecimal averageDailySpending = calculateAverageDailySpending(totalExpenses, targetMonth);
        Map<ExpenseCategory, CategoryStats> categoryMap = aggregateCategoryStats(currentExpenses, totalExpenses);
        TopCategoryInfo topCategoryInfo = determineTopCategory(categoryMap);

        List<CategoryBreakdownResponse> categoryBreakdown = new ArrayList<>();
        for (Map.Entry<ExpenseCategory, CategoryStats> entry : categoryMap.entrySet()) {
            CategoryStats stats = entry.getValue();
            categoryBreakdown.add(new CategoryBreakdownResponse(
                    entry.getKey(),
                    stats.totalAmount(),
                    stats.transactionCount(),
                    stats.percentage()
            ));
        }
        categoryBreakdown.sort(Comparator
                .comparing(CategoryBreakdownResponse::totalAmount, Comparator.reverseOrder())
                .thenComparing(item -> item.category().name())
        );

        PreviousMonthComparison prevComparison = calculatePreviousMonthComparison(
                totalExpenses,
                calculateTotalAmount(prevExpenses),
                prevMonth
        );

        LocalDate today = LocalDate.now(clock);
        boolean isIncompleteMonth = targetMonth.equals(YearMonth.from(today));

        return new FinancialInsightInput(
                targetMonth.toString(),
                CURRENCY_INR,
                totalExpenses,
                transactionCount,
                averageDailySpending,
                topCategoryInfo.category(),
                topCategoryInfo.amount(),
                Collections.unmodifiableList(categoryBreakdown),
                prevComparison.previousMonth(),
                prevComparison.previousMonthTotal(),
                prevComparison.difference(),
                prevComparison.percentageChange(),
                prevComparison.direction(),
                isIncompleteMonth
        );
    }

    private YearMonth resolveAndValidateMonth(YearMonth monthParam) {
        LocalDate today = LocalDate.now(clock);
        YearMonth currentMonth = YearMonth.from(today);
        if (monthParam == null) {
            return currentMonth;
        }
        if (monthParam.isAfter(currentMonth)) {
            throw new InvalidRequestException("Reporting month cannot be in the future: " + monthParam);
        }
        return monthParam;
    }

    private int parseLimit(Integer limitParam) {
        if (limitParam == null) {
            return 5;
        }
        if (limitParam < 1 || limitParam > 10) {
            throw new InvalidRequestException("Limit must be between 1 and 10");
        }
        return limitParam;
    }

    private int parseMonthsCount(Integer monthsParam) {
        if (monthsParam == null) {
            return 6;
        }
        if (monthsParam < 1 || monthsParam > 12) {
            throw new InvalidRequestException("Months parameter must be between 1 and 12");
        }
        return monthsParam;
    }

    private BigDecimal calculateTotalAmount(List<DownstreamExpenseResponse> expenses) {
        BigDecimal sum = BigDecimal.ZERO;
        for (DownstreamExpenseResponse exp : expenses) {
            if (exp.amount() != null) {
                sum = sum.add(exp.amount());
            }
        }
        return sum.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal calculateAverageDailySpending(BigDecimal totalExpenses, YearMonth targetMonth) {
        if (totalExpenses.compareTo(BigDecimal.ZERO) == 0) {
            return ZERO_MONEY;
        }

        LocalDate today = LocalDate.now(clock);
        YearMonth currentMonth = YearMonth.from(today);

        int daysToDivide;
        if (targetMonth.equals(currentMonth)) {
            daysToDivide = today.getDayOfMonth();
        } else {
            daysToDivide = targetMonth.lengthOfMonth();
        }

        if (daysToDivide <= 0) {
            return ZERO_MONEY;
        }

        return totalExpenses.divide(BigDecimal.valueOf(daysToDivide), 2, RoundingMode.HALF_UP);
    }

    private Map<ExpenseCategory, CategoryStats> aggregateCategoryStats(
            List<DownstreamExpenseResponse> expenses,
            BigDecimal totalExpenses) {
        Map<ExpenseCategory, CategoryStatsAccumulator> accumulatorMap = new EnumMap<>(ExpenseCategory.class);

        for (DownstreamExpenseResponse exp : expenses) {
            if (exp.category() != null && exp.amount() != null) {
                accumulatorMap.computeIfAbsent(exp.category(), k -> new CategoryStatsAccumulator())
                        .add(exp.amount());
            }
        }

        Map<ExpenseCategory, CategoryStats> resultMap = new EnumMap<>(ExpenseCategory.class);
        boolean hasTotal = totalExpenses.compareTo(BigDecimal.ZERO) > 0;

        for (Map.Entry<ExpenseCategory, CategoryStatsAccumulator> entry : accumulatorMap.entrySet()) {
            BigDecimal categoryTotal = entry.getValue().totalAmount.setScale(2, RoundingMode.HALF_UP);
            int count = entry.getValue().count;

            BigDecimal percentage;
            if (hasTotal) {
                percentage = categoryTotal.multiply(HUNDRED).divide(totalExpenses, 2, RoundingMode.HALF_UP);
            } else {
                percentage = ZERO_MONEY;
            }

            resultMap.put(entry.getKey(), new CategoryStats(categoryTotal, count, percentage));
        }

        return resultMap;
    }

    private TopCategoryInfo determineTopCategory(Map<ExpenseCategory, CategoryStats> categoryMap) {
        if (categoryMap.isEmpty()) {
            return new TopCategoryInfo(null, ZERO_MONEY);
        }

        ExpenseCategory bestCategory = null;
        BigDecimal bestAmount = ZERO_MONEY;

        for (Map.Entry<ExpenseCategory, CategoryStats> entry : categoryMap.entrySet()) {
            ExpenseCategory category = entry.getKey();
            BigDecimal amount = entry.getValue().totalAmount();

            if (bestCategory == null) {
                bestCategory = category;
                bestAmount = amount;
            } else {
                int cmp = amount.compareTo(bestAmount);
                if (cmp > 0) {
                    bestCategory = category;
                    bestAmount = amount;
                } else if (cmp == 0) {
                    if (category.name().compareTo(bestCategory.name()) < 0) {
                        bestCategory = category;
                        bestAmount = amount;
                    }
                }
            }
        }

        if (bestAmount.compareTo(BigDecimal.ZERO) == 0) {
            return new TopCategoryInfo(null, ZERO_MONEY);
        }

        return new TopCategoryInfo(bestCategory, bestAmount);
    }

    private PreviousMonthComparison calculatePreviousMonthComparison(
            BigDecimal currentTotal,
            BigDecimal prevTotal,
            YearMonth prevMonth) {
        BigDecimal difference = currentTotal.subtract(prevTotal).setScale(2, RoundingMode.HALF_UP);

        int currentCmpZero = currentTotal.compareTo(BigDecimal.ZERO);
        int prevCmpZero = prevTotal.compareTo(BigDecimal.ZERO);

        BigDecimal percentageChange;
        if (prevCmpZero > 0) {
            if (currentCmpZero == 0) {
                percentageChange = NEGATIVE_HUNDRED_PERCENT;
            } else {
                percentageChange = difference.multiply(HUNDRED).divide(prevTotal, 2, RoundingMode.HALF_UP);
            }
        } else {
            if (currentCmpZero == 0) {
                percentageChange = ZERO_MONEY;
            } else {
                percentageChange = null;
            }
        }

        int diffCmp = difference.compareTo(BigDecimal.ZERO);
        SpendingDirection direction;
        if (diffCmp > 0) {
            direction = SpendingDirection.INCREASED;
        } else if (diffCmp < 0) {
            direction = SpendingDirection.DECREASED;
        } else {
            direction = SpendingDirection.UNCHANGED;
        }

        return new PreviousMonthComparison(
                prevMonth.toString(),
                prevTotal,
                difference,
                percentageChange,
                direction
        );
    }

    private static class CategoryStatsAccumulator {
        private BigDecimal totalAmount = BigDecimal.ZERO;
        private int count = 0;

        public void add(BigDecimal amount) {
            this.totalAmount = this.totalAmount.add(amount);
            this.count++;
        }
    }

    private record CategoryStats(BigDecimal totalAmount, int transactionCount, BigDecimal percentage) {}

    private record TopCategoryInfo(ExpenseCategory category, BigDecimal amount) {}
}
