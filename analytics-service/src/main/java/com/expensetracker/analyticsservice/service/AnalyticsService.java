package com.expensetracker.analyticsservice.service;

import com.expensetracker.analyticsservice.dto.CategoryBreakdownResponse;
import com.expensetracker.analyticsservice.dto.FinancialInsightInput;
import com.expensetracker.analyticsservice.dto.MonthlySummaryResponse;
import com.expensetracker.analyticsservice.dto.MonthlyTrendResponse;
import java.time.YearMonth;
import java.util.List;
import org.springframework.security.oauth2.jwt.Jwt;

public interface AnalyticsService {

    MonthlySummaryResponse getMonthlySummary(Jwt jwt, YearMonth month);

    List<CategoryBreakdownResponse> getCategoryBreakdown(Jwt jwt, YearMonth month);

    List<CategoryBreakdownResponse> getTopCategories(Jwt jwt, YearMonth month, Integer limit);

    List<MonthlyTrendResponse> getMonthlyTrends(Jwt jwt, Integer months);

    FinancialInsightInput buildFinancialSnapshot(Jwt jwt, YearMonth month);
}
