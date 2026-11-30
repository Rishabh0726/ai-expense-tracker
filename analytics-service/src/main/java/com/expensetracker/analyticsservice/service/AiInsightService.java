package com.expensetracker.analyticsservice.service;

import com.expensetracker.analyticsservice.dto.AiInsightResponse;
import com.expensetracker.analyticsservice.dto.PagedAiInsightResponse;
import java.time.YearMonth;
import org.springframework.security.oauth2.jwt.Jwt;

public interface AiInsightService {

    AiInsightResponse generateInsight(Jwt jwt, YearMonth month);

    PagedAiInsightResponse getInsightHistory(Jwt jwt, YearMonth month, Integer page, Integer size);
}
