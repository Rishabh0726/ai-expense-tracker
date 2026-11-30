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

import com.expensetracker.analyticsservice.client.GeminiClient;
import com.expensetracker.analyticsservice.config.GeminiProperties;
import com.expensetracker.analyticsservice.dto.AiInsightResponse;
import com.expensetracker.analyticsservice.dto.CategoryBreakdownResponse;
import com.expensetracker.analyticsservice.dto.ExpenseCategory;
import com.expensetracker.analyticsservice.dto.FinancialInsightInput;
import com.expensetracker.analyticsservice.dto.GeminiInsightResult;
import com.expensetracker.analyticsservice.dto.PagedAiInsightResponse;
import com.expensetracker.analyticsservice.dto.SpendingDirection;
import com.expensetracker.analyticsservice.entity.AiInsight;
import com.expensetracker.analyticsservice.exception.BadGatewayException;
import com.expensetracker.analyticsservice.exception.InvalidRequestException;
import com.expensetracker.analyticsservice.exception.ServiceUnavailableException;
import com.expensetracker.analyticsservice.exception.UnprocessableEntityException;
import com.expensetracker.analyticsservice.repository.AiInsightRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.oauth2.jwt.Jwt;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class AiInsightServiceImplTest {

    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final Instant FIXED_INSTANT = Instant.parse("2026-03-15T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC);

    @Mock
    private AnalyticsService analyticsService;

    @Mock
    private GeminiClient geminiClient;

    @Mock
    private AiInsightRepository aiInsightRepository;

    private JsonMapper jsonMapper;
    private GeminiProperties geminiProperties;
    private AiInsightServiceImpl aiInsightService;
    private Jwt jwt;

    @BeforeEach
    void setUp() {
        jsonMapper = JsonMapper.builder().build();
        geminiProperties = new GeminiProperties(
                "https://generativelanguage.googleapis.com",
                "gemini-3.8-flash",
                "test-key",
                Duration.ofSeconds(3),
                Duration.ofSeconds(20)
        );

        aiInsightService = new AiInsightServiceImpl(
                analyticsService,
                geminiClient,
                geminiProperties,
                aiInsightRepository,
                FIXED_CLOCK,
                jsonMapper
        );

        jwt = Jwt.withTokenValue("synthetic.jwt.token")
                .header("alg", "HS256")
                .subject(USER_ID.toString())
                .build();
    }

    private FinancialInsightInput createSampleSnapshot(YearMonth month) {
        return new FinancialInsightInput(
                month.toString(),
                "INR",
                new BigDecimal("4000.00"),
                3,
                new BigDecimal("266.67"),
                ExpenseCategory.FOOD,
                new BigDecimal("3000.00"),
                List.of(
                        new CategoryBreakdownResponse(ExpenseCategory.FOOD, new BigDecimal("3000.00"), 2, new BigDecimal("75.00")),
                        new CategoryBreakdownResponse(ExpenseCategory.TRANSPORT, new BigDecimal("1000.00"), 1, new BigDecimal("25.00"))
                ),
                month.minusMonths(1).toString(),
                new BigDecimal("2000.00"),
                new BigDecimal("2000.00"),
                new BigDecimal("100.00"),
                SpendingDirection.INCREASED,
                true
        );
    }

    // ==========================================
    // 1. Generation Service Tests
    // ==========================================

    @Test
    @DisplayName("Generation: Successful generation and persistence with correct fields and model")
    void generateInsight_success() {
        YearMonth march = YearMonth.of(2026, 3);
        FinancialInsightInput snapshot = createSampleSnapshot(march);
        GeminiInsightResult aiResult = new GeminiInsightResult(
                "Food is 75% of your total expenses.",
                List.of("Cut down on dining out.", "Set a food budget.")
        );

        when(analyticsService.buildFinancialSnapshot(jwt, march)).thenReturn(snapshot);
        when(geminiClient.generateInsight(snapshot)).thenReturn(aiResult);
        when(aiInsightRepository.save(any(AiInsight.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AiInsightResponse response = aiInsightService.generateInsight(jwt, march);

        assertThat(response.id()).isNotNull();
        assertThat(response.month()).isEqualTo("2026-03");
        assertThat(response.insightText()).isEqualTo("Food is 75% of your total expenses.");
        assertThat(response.recommendations()).containsExactly("Cut down on dining out.", "Set a food budget.");
        assertThat(response.model()).isEqualTo("gemini-3.8-flash");
        assertThat(response.summaryData()).isEqualTo(snapshot);
        assertThat(response.generatedAt()).isEqualTo(LocalDateTime.now(FIXED_CLOCK));

        ArgumentCaptor<AiInsight> entityCaptor = ArgumentCaptor.forClass(AiInsight.class);
        verify(aiInsightRepository).save(entityCaptor.capture());
        AiInsight saved = entityCaptor.getValue();
        assertThat(saved.getUserId()).isEqualTo(USER_ID);
        assertThat(saved.getMonth()).isEqualTo("2026-03");
        assertThat(saved.getModel()).isEqualTo("gemini-3.8-flash");
    }

    @Test
    @DisplayName("Generation: Empty expenses throws UnprocessableEntityException without invoking Gemini or saving")
    void generateInsight_emptyExpenses_throws422() {
        YearMonth march = YearMonth.of(2026, 3);
        when(analyticsService.buildFinancialSnapshot(jwt, march))
                .thenThrow(new UnprocessableEntityException("Cannot generate AI insight: no expenses recorded for month 2026-03"));

        assertThatThrownBy(() -> aiInsightService.generateInsight(jwt, march))
                .isInstanceOf(UnprocessableEntityException.class)
                .hasMessageContaining("no expenses recorded");

        verifyNoInteractions(geminiClient);
        verifyNoInteractions(aiInsightRepository);
    }

    @Test
    @DisplayName("Generation: Downstream Expense Service failure prevents Gemini call and persistence")
    void generateInsight_downstreamExpenseFailure() {
        YearMonth march = YearMonth.of(2026, 3);
        when(analyticsService.buildFinancialSnapshot(jwt, march))
                .thenThrow(new BadGatewayException("Downstream Expense Service returned client error status 403"));

        assertThatThrownBy(() -> aiInsightService.generateInsight(jwt, march))
                .isInstanceOf(BadGatewayException.class)
                .hasMessageContaining("status 403");

        verifyNoInteractions(geminiClient);
        verifyNoInteractions(aiInsightRepository);
    }

    @Test
    @DisplayName("Generation: GeminiClient failure prevents database save")
    void generateInsight_geminiFailure_preventsSave() {
        YearMonth march = YearMonth.of(2026, 3);
        FinancialInsightInput snapshot = createSampleSnapshot(march);

        when(analyticsService.buildFinancialSnapshot(jwt, march)).thenReturn(snapshot);
        when(geminiClient.generateInsight(snapshot))
                .thenThrow(new ServiceUnavailableException("AI insight generation network failure"));

        assertThatThrownBy(() -> aiInsightService.generateInsight(jwt, march))
                .isInstanceOf(ServiceUnavailableException.class)
                .hasMessageContaining("network failure");

        verifyNoInteractions(aiInsightRepository);
    }

    @Test
    @DisplayName("Generation: Database failure does not return successful result")
    void generateInsight_databaseFailure_throwsException() {
        YearMonth march = YearMonth.of(2026, 3);
        FinancialInsightInput snapshot = createSampleSnapshot(march);
        GeminiInsightResult aiResult = new GeminiInsightResult("Text", List.of("Rec"));

        when(analyticsService.buildFinancialSnapshot(jwt, march)).thenReturn(snapshot);
        when(geminiClient.generateInsight(snapshot)).thenReturn(aiResult);
        when(aiInsightRepository.save(any(AiInsight.class))).thenThrow(new RuntimeException("Database connectivity lost"));

        assertThatThrownBy(() -> aiInsightService.generateInsight(jwt, march))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Database connectivity lost");
    }

    // ==========================================
    // 2. History Service Tests
    // ==========================================

    @Test
    @DisplayName("History: Paginated retrieval scoped to authenticated user with deterministic sorting")
    void getInsightHistory_paginatedUserScoped() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();
        LocalDateTime t1 = LocalDateTime.now(FIXED_CLOCK);
        LocalDateTime t2 = t1.minusHours(1);

        String snapshotJson = "{\"month\":\"2026-03\",\"totalExpenses\":4000.00}";

        List<AiInsight> entities = List.of(
                new AiInsight(id1, USER_ID, "2026-03", "Insight 1", List.of("R1"), snapshotJson, "gemini-3.8-flash", t1),
                new AiInsight(id2, USER_ID, "2026-03", "Insight 2", List.of("R2"), snapshotJson, "gemini-3.8-flash", t2)
        );
        Page<AiInsight> pageResult = new PageImpl<>(entities);

        when(aiInsightRepository.findByUserIdOrderByGeneratedAtDescIdDesc(eq(USER_ID), any(Pageable.class)))
                .thenReturn(pageResult);

        PagedAiInsightResponse result = aiInsightService.getInsightHistory(jwt, null, 0, 10);

        assertThat(result.content()).hasSize(2);
        assertThat(result.totalElements()).isEqualTo(2);
        assertThat(result.content().get(0).id()).isEqualTo(id1);
        assertThat(result.content().get(1).id()).isEqualTo(id2);

        verifyNoInteractions(geminiClient);
        verifyNoInteractions(analyticsService);
    }

    @Test
    @DisplayName("History: Filtered by specific month")
    void getInsightHistory_filteredByMonth() {
        YearMonth march = YearMonth.of(2026, 3);
        Page<AiInsight> emptyPage = new PageImpl<>(Collections.emptyList());

        when(aiInsightRepository.findByUserIdAndMonthOrderByGeneratedAtDescIdDesc(eq(USER_ID), eq("2026-03"), any(Pageable.class)))
                .thenReturn(emptyPage);

        PagedAiInsightResponse result = aiInsightService.getInsightHistory(jwt, march, 0, 10);

        assertThat(result.content()).isEmpty();
        verify(aiInsightRepository).findByUserIdAndMonthOrderByGeneratedAtDescIdDesc(eq(USER_ID), eq("2026-03"), any(Pageable.class));
    }

    @Test
    @DisplayName("History: Future month filter is rejected with InvalidRequestException")
    void getInsightHistory_futureMonthRejected() {
        YearMonth futureMonth = YearMonth.of(2026, 4);

        assertThatThrownBy(() -> aiInsightService.getInsightHistory(jwt, futureMonth, 0, 10))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Reporting month cannot be in the future");

        verifyNoInteractions(aiInsightRepository);
    }

    @Test
    @DisplayName("History: Negative page or invalid size rejected with InvalidRequestException")
    void getInsightHistory_invalidPaginationParameters() {
        assertThatThrownBy(() -> aiInsightService.getInsightHistory(jwt, null, -1, 10))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Page index must not be negative");

        assertThatThrownBy(() -> aiInsightService.getInsightHistory(jwt, null, 0, 0))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Page size must be between 1 and 100");

        assertThatThrownBy(() -> aiInsightService.getInsightHistory(jwt, null, 0, 101))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("Page size must be between 1 and 100");
    }

    // ==========================================
    // 3. Day 3E Regression: Month Resolution & JSON Persistence
    // ==========================================

    @Test
    @DisplayName("Generation: Omitted month resolves current month and persists snapshot correctly")
    void generateInsight_omittedMonth_resolvesCurrentMonthAndPersists() {
        YearMonth march = YearMonth.of(2026, 3);
        FinancialInsightInput snapshot = createSampleSnapshot(march);
        GeminiInsightResult aiResult = new GeminiInsightResult(
                "Insight text.",
                List.of("Rec 1")
        );

        when(analyticsService.buildFinancialSnapshot(jwt, null)).thenReturn(snapshot);
        when(geminiClient.generateInsight(snapshot)).thenReturn(aiResult);
        when(aiInsightRepository.save(any(AiInsight.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AiInsightResponse response = aiInsightService.generateInsight(jwt, null);

        assertThat(response.month()).isEqualTo("2026-03");
        verify(analyticsService).buildFinancialSnapshot(jwt, null);

        ArgumentCaptor<AiInsight> entityCaptor = ArgumentCaptor.forClass(AiInsight.class);
        verify(aiInsightRepository).save(entityCaptor.capture());
        assertThat(entityCaptor.getValue().getMonth()).isEqualTo("2026-03");
    }

    @Test
    @DisplayName("Persistence: Corrupted summaryData JSON in entity does not produce fabricated snapshot")
    void mapToResponse_corruptedJson_doesNotFabricateSnapshot() {
        UUID id = UUID.randomUUID();
        LocalDateTime t1 = LocalDateTime.now(FIXED_CLOCK);

        AiInsight entityWithCorruptedJson = new AiInsight(
                id,
                USER_ID,
                "2026-03",
                "Insight text",
                List.of("Rec 1"),
                "{\"invalid-json-data",
                "gemini-3.8-flash",
                t1
        );

        Page<AiInsight> pageResult = new PageImpl<>(List.of(entityWithCorruptedJson));
        when(aiInsightRepository.findByUserIdOrderByGeneratedAtDescIdDesc(eq(USER_ID), any(Pageable.class)))
                .thenReturn(pageResult);

        PagedAiInsightResponse result = aiInsightService.getInsightHistory(jwt, null, 0, 10);

        assertThat(result.content()).hasSize(1);
        AiInsightResponse response = result.content().get(0);
        // summaryData must be null, never fabricated
        assertThat(response.summaryData()).isNull();
        assertThat(response.insightText()).isEqualTo("Insight text");
    }

    @Test
    @DisplayName("JSON: Round-trip serialization preserves exact BigDecimal precision and field names")
    void jsonRoundTrip_preservesBigDecimalPrecisionAndFieldNames() throws Exception {
        YearMonth march = YearMonth.of(2026, 3);
        FinancialInsightInput original = createSampleSnapshot(march);

        String json = jsonMapper.writeValueAsString(original);

        // Verify JSON string contains expected field names and no double serialization
        assertThat(json).contains("\"month\":\"2026-03\"");
        assertThat(json).contains("\"currency\":\"INR\"");
        assertThat(json).contains("\"totalExpenses\":4000.00");
        assertThat(json).contains("\"categoryBreakdown\":[");
        assertThat(json).contains("\"previousMonth\":\"2026-02\"");
        assertThat(json).contains("\"spendingDirection\":\"INCREASED\"");

        FinancialInsightInput deserialized = jsonMapper.readValue(json, FinancialInsightInput.class);

        assertThat(deserialized.month()).isEqualTo(original.month());
        assertThat(deserialized.totalExpenses()).isEqualByComparingTo(original.totalExpenses());
        assertThat(deserialized.transactionCount()).isEqualTo(original.transactionCount());
        assertThat(deserialized.averageDailySpending()).isEqualByComparingTo(original.averageDailySpending());
        assertThat(deserialized.topCategory()).isEqualTo(original.topCategory());
        assertThat(deserialized.categoryBreakdown()).hasSize(2);
        assertThat(deserialized.categoryBreakdown().get(0).totalAmount())
                .isEqualByComparingTo(original.categoryBreakdown().get(0).totalAmount());
        assertThat(deserialized.isIncompleteMonth()).isEqualTo(original.isIncompleteMonth());
    }
}
