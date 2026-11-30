package com.expensetracker.analyticsservice.service;

import com.expensetracker.analyticsservice.client.GeminiClient;
import com.expensetracker.analyticsservice.config.GeminiProperties;
import com.expensetracker.analyticsservice.dto.AiInsightResponse;
import com.expensetracker.analyticsservice.dto.FinancialInsightInput;
import com.expensetracker.analyticsservice.dto.GeminiInsightResult;
import com.expensetracker.analyticsservice.dto.PagedAiInsightResponse;
import com.expensetracker.analyticsservice.entity.AiInsight;
import com.expensetracker.analyticsservice.exception.InvalidRequestException;
import com.expensetracker.analyticsservice.exception.ServiceUnavailableException;
import com.expensetracker.analyticsservice.repository.AiInsightRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
public class AiInsightServiceImpl implements AiInsightService {

    private static final Logger log = LoggerFactory.getLogger(AiInsightServiceImpl.class);

    private final AnalyticsService analyticsService;
    private final GeminiClient geminiClient;
    private final GeminiProperties geminiProperties;
    private final AiInsightRepository aiInsightRepository;
    private final Clock clock;
    private final JsonMapper jsonMapper;

    @Autowired
    public AiInsightServiceImpl(
            AnalyticsService analyticsService,
            GeminiClient geminiClient,
            GeminiProperties geminiProperties,
            AiInsightRepository aiInsightRepository,
            Clock clock,
            JsonMapper jsonMapper) {
        this.analyticsService = analyticsService;
        this.geminiClient = geminiClient;
        this.geminiProperties = geminiProperties;
        this.aiInsightRepository = aiInsightRepository;
        this.clock = clock;
        this.jsonMapper = jsonMapper;
    }

    @Override
    public AiInsightResponse generateInsight(Jwt jwt, YearMonth month) {
        UUID userId = extractUserId(jwt);

        // 1. Build consistent deterministic financial snapshot (rejects empty/future months before Gemini)
        FinancialInsightInput snapshot = analyticsService.buildFinancialSnapshot(jwt, month);

        // 2. Invoke GeminiClient passing only aggregates
        GeminiInsightResult aiResult = geminiClient.generateInsight(snapshot);

        // 3. Serialize snapshot as JSON for historical persistence
        String snapshotJson;
        try {
            snapshotJson = jsonMapper.writeValueAsString(snapshot);
        } catch (Exception ex) {
            log.error("Failed to serialize financial snapshot for insight persistence", ex);
            throw new ServiceUnavailableException("Failed to serialize financial snapshot for persistence", ex);
        }

        LocalDateTime generatedAt = LocalDateTime.now(clock);
        UUID insightId = UUID.randomUUID();
        String modelName = geminiProperties.model();

        AiInsight entity = new AiInsight(
                insightId,
                userId,
                snapshot.month(),
                aiResult.insightText(),
                aiResult.recommendations(),
                snapshotJson,
                modelName,
                generatedAt
        );

        // 4. Short transaction persistence via Spring Data repository proxy
        AiInsight savedEntity = aiInsightRepository.save(entity);

        return mapToResponse(savedEntity, snapshot);
    }

    @Override
    public PagedAiInsightResponse getInsightHistory(Jwt jwt, YearMonth month, Integer pageParam, Integer sizeParam) {
        UUID userId = extractUserId(jwt);
        int page = parsePage(pageParam);
        int size = parseSize(sizeParam);

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "generatedAt", "id"));

        Page<AiInsight> entityPage;
        if (month != null) {
            validateHistoryMonth(month);
            entityPage = aiInsightRepository.findByUserIdAndMonthOrderByGeneratedAtDescIdDesc(userId, month.toString(), pageable);
        } else {
            entityPage = aiInsightRepository.findByUserIdOrderByGeneratedAtDescIdDesc(userId, pageable);
        }

        List<AiInsightResponse> content = new ArrayList<>();
        for (AiInsight entity : entityPage.getContent()) {
            content.add(mapToResponse(entity, null));
        }

        return new PagedAiInsightResponse(
                content,
                entityPage.getTotalElements(),
                entityPage.getTotalPages(),
                entityPage.getNumber()
        );
    }

    private UUID extractUserId(Jwt jwt) {
        if (jwt == null) {
            throw new InvalidRequestException("Authenticated JWT is required");
        }
        String sub = jwt.getSubject();
        if (sub == null || sub.isBlank()) {
            throw new InvalidRequestException("Missing subject in authenticated JWT");
        }
        try {
            return UUID.fromString(sub);
        } catch (IllegalArgumentException ex) {
            throw new InvalidRequestException("Authenticated JWT subject must be a valid UUID");
        }
    }

    private int parsePage(Integer pageParam) {
        if (pageParam == null) {
            return 0;
        }
        if (pageParam < 0) {
            throw new InvalidRequestException("Page index must not be negative");
        }
        return pageParam;
    }

    private int parseSize(Integer sizeParam) {
        if (sizeParam == null) {
            return 10;
        }
        if (sizeParam < 1 || sizeParam > 100) {
            throw new InvalidRequestException("Page size must be between 1 and 100");
        }
        return sizeParam;
    }

    private void validateHistoryMonth(YearMonth month) {
        YearMonth currentMonth = YearMonth.from(LocalDateTime.now(clock));
        if (month.isAfter(currentMonth)) {
            throw new InvalidRequestException("Reporting month cannot be in the future: " + month);
        }
    }

    private AiInsightResponse mapToResponse(AiInsight entity, FinancialInsightInput preloadedSnapshot) {
        FinancialInsightInput snapshot = preloadedSnapshot;
        if (snapshot == null && entity.getSummaryData() != null) {
            try {
                snapshot = jsonMapper.readValue(entity.getSummaryData(), FinancialInsightInput.class);
            } catch (Exception ex) {
                log.warn("Failed to deserialize historical summaryData for insight id={}, exception={}",
                        entity.getId(), ex.getClass().getSimpleName());
            }
        }

        return new AiInsightResponse(
                entity.getId(),
                entity.getMonth(),
                entity.getInsightText(),
                entity.getRecommendations(),
                entity.getModel(),
                snapshot,
                entity.getGeneratedAt()
        );
    }
}
