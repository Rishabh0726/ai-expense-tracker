package com.expensetracker.alertservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expensetracker.alertservice.dto.CreateBudgetRequest;
import com.expensetracker.alertservice.entity.Alert;
import com.expensetracker.alertservice.entity.AlertType;
import com.expensetracker.alertservice.entity.Budget;
import com.expensetracker.alertservice.entity.ExpenseCategory;
import com.expensetracker.alertservice.repository.AlertRepository;
import com.expensetracker.alertservice.repository.BudgetRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@Tag("mysql-rollback")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@ActiveProfiles("mysql-rollback")
@ContextConfiguration(initializers = AlertMySqlRollbackTest.IsolatedRollbackDatabaseInitializer.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AlertMySqlRollbackTest {

    private static final String APPROVED_ENDPOINT_PREFIX = "jdbc:mysql://127.0.0.1:3308/alerts_rollback_test";
    private static final String APPROVED_DATABASE_NAME = "alerts_rollback_test";
    private static final String EXPECTED_EXPENSE_SERVICE_URL = "http://127.0.0.1:0";
    private static final String TARGET_MONTH = "2026-11";

    private final BudgetPersistenceService budgetPersistenceService;
    private final BudgetRepository budgetRepository;
    private final AlertRepository alertRepository;
    private final PlatformTransactionManager transactionManager;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;
    private final Clock clock;
    private final String configuredDatasourceUrl;

    @Autowired
    AlertMySqlRollbackTest(
            BudgetPersistenceService budgetPersistenceService,
            BudgetRepository budgetRepository,
            AlertRepository alertRepository,
            PlatformTransactionManager transactionManager,
            EntityManager entityManager,
            JdbcTemplate jdbcTemplate,
            DataSource dataSource,
            Clock clock,
            @Value("${spring.datasource.url}") String configuredDatasourceUrl) {
        this.budgetPersistenceService = budgetPersistenceService;
        this.budgetRepository = budgetRepository;
        this.alertRepository = alertRepository;
        this.transactionManager = transactionManager;
        this.entityManager = entityManager;
        this.jdbcTemplate = jdbcTemplate;
        this.dataSource = dataSource;
        this.clock = clock;
        this.configuredDatasourceUrl = configuredDatasourceUrl;
    }

    @BeforeAll
    void verifyIsolatedRollbackDatabaseTarget() throws SQLException {
        assertApprovedJdbcEndpoint(configuredDatasourceUrl, "spring.datasource.url");

        try (Connection connection = dataSource.getConnection()) {
            String metadataUrl = connection.getMetaData().getURL();
            assertApprovedJdbcEndpoint(metadataUrl, "Connection.getMetaData().getURL()");
        }

        String actualDatabase = jdbcTemplate.queryForObject("SELECT DATABASE()", String.class);
        if (!APPROVED_DATABASE_NAME.equalsIgnoreCase(actualDatabase)) {
            throw new IllegalStateException(
                    "Fail-fast safety guard rejected execution: expected database '"
                            + APPROVED_DATABASE_NAME + "' but connected to '" + actualDatabase + "'");
        }
    }

    @Test
    void saveNewBudgetWithInitialAlerts_intentionalExceptionBeforeCommit_rollsBackBudgetAndAlertsAtomically() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

        UUID syntheticUserId = UUID.randomUUID();
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("1000.00"),
                TARGET_MONTH);
        BigDecimal currentSpent = new BigDecimal("850.00");
        LocalDateTime evaluatedAt = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);

        TransactionTemplate txTemplate = newRepeatableReadTemplate(TransactionDefinition.PROPAGATION_REQUIRED);
        AtomicReference<UUID> capturedBudgetId = new AtomicReference<>();

        assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            assertThat(status.isNewTransaction()).isTrue();

            Budget savedBudget = budgetPersistenceService.saveNewBudgetWithInitialAlerts(
                    syntheticUserId, request, currentSpent, evaluatedAt);
            UUID budgetId = savedBudget.getId();
            assertThat(budgetId).isNotNull();
            capturedBudgetId.set(budgetId);

            entityManager.flush();
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            assertThat(status.isCompleted()).isFalse();

            Number inTxBudgetCount = (Number) entityManager
                    .createNativeQuery("SELECT COUNT(*) FROM budgets WHERE id = :id")
                    .setParameter("id", budgetId.toString())
                    .getSingleResult();
            Number inTxAlertCount = (Number) entityManager
                    .createNativeQuery("SELECT COUNT(*) FROM alerts WHERE budget_id = :id")
                    .setParameter("id", budgetId.toString())
                    .getSingleResult();
            assertThat(inTxBudgetCount.longValue()).isEqualTo(1L);
            assertThat(inTxAlertCount.longValue()).isEqualTo(2L);

            List<String> inTxAlertTypes = jdbcTemplate.queryForList(
                    "SELECT alert_type FROM alerts WHERE budget_id = ?",
                    String.class,
                    budgetId.toString());
            assertThat(inTxAlertTypes).containsExactlyInAnyOrder(
                    AlertType.THRESHOLD_50.name(),
                    AlertType.THRESHOLD_80.name());

            throw new IntentionalRollbackException("Simulated failure before commit on budget creation");
        }))
                .isInstanceOf(IntentionalRollbackException.class)
                .hasMessage("Deliberate rollback check: Simulated failure before commit on budget creation");

        UUID rolledBackBudgetId = capturedBudgetId.get();
        assertThat(rolledBackBudgetId).isNotNull();
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

        TransactionTemplate independentReadTx = newReadOnlyTemplate();
        independentReadTx.executeWithoutResult(status -> {
            Integer budgetsById = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM budgets WHERE id = ?",
                    Integer.class,
                    rolledBackBudgetId.toString());
            Integer budgetsByUser = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM budgets WHERE user_id = ?",
                    Integer.class,
                    syntheticUserId.toString());
            Integer alertsByBudget = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM alerts WHERE budget_id = ?",
                    Integer.class,
                    rolledBackBudgetId.toString());
            Integer alertsByUser = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM alerts WHERE user_id = ?",
                    Integer.class,
                    syntheticUserId.toString());

            assertThat(budgetsById).isZero();
            assertThat(budgetsByUser).isZero();
            assertThat(alertsByBudget).isZero();
            assertThat(alertsByUser).isZero();
        });

        assertThat(budgetRepository.findById(rolledBackBudgetId.toString())).isEmpty();
        assertThat(alertRepository.findAllByUserIdOrderByTriggeredAtDescIdDesc(syntheticUserId.toString())).isEmpty();
    }

    @Test
    void saveNewBudgetWithInitialAlerts_normalCompletion_commitsBudgetAndInitialAlertsControl() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

        UUID syntheticUserId = UUID.randomUUID();
        CreateBudgetRequest request = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                new BigDecimal("1000.00"),
                TARGET_MONTH);
        BigDecimal currentSpent = new BigDecimal("850.00");
        LocalDateTime evaluatedAt = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);

        TransactionTemplate txTemplate = newRepeatableReadTemplate(TransactionDefinition.PROPAGATION_REQUIRED);
        UUID committedBudgetId = null;

        try {
            committedBudgetId = txTemplate.execute(status -> {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                assertThat(status.isNewTransaction()).isTrue();

                Budget savedBudget = budgetPersistenceService.saveNewBudgetWithInitialAlerts(
                        syntheticUserId, request, currentSpent, evaluatedAt);
                entityManager.flush();
                return savedBudget.getId();
            });

            assertThat(committedBudgetId).isNotNull();
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

            assertBudgetState(committedBudgetId, new BigDecimal("1000.00"), currentSpent, evaluatedAt, 2);

            Map<String, Object> budgetIdentity = jdbcTemplate.queryForMap(
                    "SELECT user_id, category, month FROM budgets WHERE id = ?",
                    committedBudgetId.toString());
            assertThat(budgetIdentity.get("user_id")).isEqualTo(syntheticUserId.toString());
            assertThat(budgetIdentity.get("category")).isEqualTo(ExpenseCategory.FOOD.name());
            assertThat(budgetIdentity.get("month")).isEqualTo(TARGET_MONTH);

            List<Map<String, Object>> alertRows = jdbcTemplate.queryForList(
                    "SELECT user_id, budget_id, alert_type, is_read FROM alerts WHERE budget_id = ?",
                    committedBudgetId.toString());
            assertThat(alertRows).hasSize(2);
            for (Map<String, Object> alertRow : alertRows) {
                assertThat(alertRow.get("user_id")).isEqualTo(syntheticUserId.toString());
                assertThat(alertRow.get("budget_id")).isEqualTo(committedBudgetId.toString());
                assertThat((Boolean) alertRow.get("is_read")).isFalse();
            }
            assertThat(alertRows)
                    .extracting(row -> (String) row.get("alert_type"))
                    .containsExactlyInAnyOrder(AlertType.THRESHOLD_50.name(), AlertType.THRESHOLD_80.name());

            Optional<Budget> repoBudget = budgetRepository.findById(committedBudgetId.toString());
            List<Alert> repoAlerts = alertRepository.findAllByUserIdOrderByTriggeredAtDescIdDesc(syntheticUserId.toString());
            assertThat(repoBudget).isPresent();
            assertThat(repoBudget.get().getUserId()).isEqualTo(syntheticUserId);
            assertThat(repoBudget.get().getMonthlyLimit()).isEqualByComparingTo("1000.00");
            assertThat(repoBudget.get().getLastEvaluatedTotal()).isEqualByComparingTo("850.00");
            assertThat(repoBudget.get().getLastEvaluatedAt()).isEqualTo(evaluatedAt);
            assertThat(repoAlerts).hasSize(2);
        } finally {
            cleanupBudgetAndAlertsById(committedBudgetId);
        }
    }

    @Test
    void executeUpdateWithReevaluation_intentionalExceptionBeforeCommit_rollsBackLimitAndNewAlertsAtomically() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

        UUID syntheticUserId = UUID.randomUUID();
        LocalDateTime initialEvaluatedAt = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS).minusSeconds(10);
        LocalDateTime updateEvaluatedAt = initialEvaluatedAt.plusSeconds(5);
        BigDecimal initialLimit = new BigDecimal("2000.00");
        BigDecimal initialSpent = new BigDecimal("800.00");
        BigDecimal reducedLimit = new BigDecimal("1000.00");

        UUID committedBudgetId = null;

        try {
            committedBudgetId = commitInitialBudgetWithoutAlerts(
                    syntheticUserId, initialLimit, initialSpent, initialEvaluatedAt);

            assertBudgetState(committedBudgetId, initialLimit, initialSpent, initialEvaluatedAt, 0);

            UUID targetBudgetId = committedBudgetId;
            TransactionTemplate txTemplate = newRepeatableReadTemplate(TransactionDefinition.PROPAGATION_REQUIRED);

            assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                assertThat(status.isNewTransaction()).isTrue();

                budgetPersistenceService.executeUpdateWithReevaluation(
                        syntheticUserId, targetBudgetId, reducedLimit, initialSpent, updateEvaluatedAt);

                entityManager.flush();
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                assertThat(status.isCompleted()).isFalse();

                BigDecimal inTxLimit = jdbcTemplate.queryForObject(
                        "SELECT monthly_limit FROM budgets WHERE id = ?",
                        BigDecimal.class,
                        targetBudgetId.toString());
                assertThat(inTxLimit).isEqualByComparingTo(reducedLimit);

                String inTxEvaluatedAt = jdbcTemplate.queryForObject(
                        "SELECT DATE_FORMAT(last_evaluated_at, '%Y-%m-%dT%H:%i:%s.%f') FROM budgets WHERE id = ?",
                        String.class,
                        targetBudgetId.toString());
                assertThat(LocalDateTime.parse(inTxEvaluatedAt)).isEqualTo(updateEvaluatedAt);

                Number inTxAlertCount = (Number) entityManager
                        .createNativeQuery("SELECT COUNT(*) FROM alerts WHERE budget_id = :id")
                        .setParameter("id", targetBudgetId.toString())
                        .getSingleResult();
                assertThat(inTxAlertCount.longValue()).isEqualTo(2L);

                List<String> inTxAlertTypes = jdbcTemplate.queryForList(
                        "SELECT alert_type FROM alerts WHERE budget_id = ?",
                        String.class,
                        targetBudgetId.toString());
                assertThat(inTxAlertTypes).containsExactlyInAnyOrder(
                        AlertType.THRESHOLD_50.name(),
                        AlertType.THRESHOLD_80.name());

                throw new IntentionalRollbackException("Simulated failure before commit on budget update");
            }))
                    .isInstanceOf(IntentionalRollbackException.class)
                    .hasMessage("Deliberate rollback check: Simulated failure before commit on budget update");

            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

            TransactionTemplate independentReadTx = newReadOnlyTemplate();
            independentReadTx.executeWithoutResult(status ->
                    assertBudgetState(targetBudgetId, initialLimit, initialSpent, initialEvaluatedAt, 0));

            Budget repoBudget = budgetRepository.findById(targetBudgetId.toString()).orElseThrow();
            assertThat(repoBudget.getMonthlyLimit()).isEqualByComparingTo(initialLimit);
            assertThat(repoBudget.getLastEvaluatedTotal()).isEqualByComparingTo(initialSpent);
            assertThat(repoBudget.getLastEvaluatedAt()).isEqualTo(initialEvaluatedAt);
            assertThat(alertRepository.findAllByUserIdOrderByTriggeredAtDescIdDesc(syntheticUserId.toString())).isEmpty();
        } finally {
            cleanupBudgetAndAlertsById(committedBudgetId);
        }
    }

    @Test
    void executeUpdateWithReevaluation_normalCompletion_commitsUpdatedLimitAndNewAlertsControl() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

        UUID syntheticUserId = UUID.randomUUID();
        LocalDateTime initialEvaluatedAt = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS).minusSeconds(10);
        LocalDateTime updateEvaluatedAt = initialEvaluatedAt.plusSeconds(5);
        BigDecimal initialLimit = new BigDecimal("2000.00");
        BigDecimal initialSpent = new BigDecimal("800.00");
        BigDecimal reducedLimit = new BigDecimal("1000.00");

        UUID committedBudgetId = null;

        try {
            committedBudgetId = commitInitialBudgetWithoutAlerts(
                    syntheticUserId, initialLimit, initialSpent, initialEvaluatedAt);

            UUID targetBudgetId = committedBudgetId;
            TransactionTemplate txTemplate = newRepeatableReadTemplate(TransactionDefinition.PROPAGATION_REQUIRED);

            txTemplate.executeWithoutResult(status -> {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                assertThat(status.isNewTransaction()).isTrue();

                budgetPersistenceService.executeUpdateWithReevaluation(
                        syntheticUserId, targetBudgetId, reducedLimit, initialSpent, updateEvaluatedAt);
                entityManager.flush();
            });

            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

            assertBudgetState(targetBudgetId, reducedLimit, initialSpent, updateEvaluatedAt, 2);

            List<String> committedAlertTypes = jdbcTemplate.queryForList(
                    "SELECT alert_type FROM alerts WHERE budget_id = ?",
                    String.class,
                    targetBudgetId.toString());
            assertThat(committedAlertTypes).containsExactlyInAnyOrder(
                    AlertType.THRESHOLD_50.name(),
                    AlertType.THRESHOLD_80.name());

            Budget repoBudget = budgetRepository.findById(targetBudgetId.toString()).orElseThrow();
            assertThat(repoBudget.getMonthlyLimit()).isEqualByComparingTo(reducedLimit);
            assertThat(repoBudget.getLastEvaluatedTotal()).isEqualByComparingTo(initialSpent);
            assertThat(repoBudget.getLastEvaluatedAt()).isEqualTo(updateEvaluatedAt);

            List<Alert> repoAlerts = alertRepository.findAllByUserIdOrderByTriggeredAtDescIdDesc(syntheticUserId.toString());
            assertThat(repoAlerts)
                    .extracting(Alert::getAlertType)
                    .containsExactlyInAnyOrder(AlertType.THRESHOLD_50, AlertType.THRESHOLD_80);
        } finally {
            cleanupBudgetAndAlertsById(committedBudgetId);
        }
    }

    private UUID commitInitialBudgetWithoutAlerts(
            UUID userId,
            BigDecimal monthlyLimit,
            BigDecimal currentSpent,
            LocalDateTime evaluatedAt) {
        CreateBudgetRequest initialRequest = new CreateBudgetRequest(
                ExpenseCategory.FOOD,
                monthlyLimit,
                TARGET_MONTH);
        TransactionTemplate fixtureTx = newRepeatableReadTemplate(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        UUID budgetId = fixtureTx.execute(status -> {
            Budget saved = budgetPersistenceService.saveNewBudgetWithInitialAlerts(
                    userId, initialRequest, currentSpent, evaluatedAt);
            entityManager.flush();
            return saved.getId();
        });
        assertThat(budgetId).isNotNull();
        return budgetId;
    }

    private void assertBudgetState(
            UUID budgetId,
            BigDecimal expectedLimit,
            BigDecimal expectedSpent,
            LocalDateTime expectedEvaluatedAt,
            int expectedAlertCount) {
        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT monthly_limit, last_evaluated_total, "
                        + "DATE_FORMAT(last_evaluated_at, '%Y-%m-%dT%H:%i:%s.%f') AS evaluated_at_str "
                        + "FROM budgets WHERE id = ?",
                budgetId.toString());
        BigDecimal actualLimit = (BigDecimal) row.get("monthly_limit");
        BigDecimal actualSpent = (BigDecimal) row.get("last_evaluated_total");
        assertThat(actualLimit.scale()).isEqualTo(2);
        assertThat(actualLimit).isEqualByComparingTo(expectedLimit);
        assertThat(actualSpent.scale()).isEqualTo(2);
        assertThat(actualSpent).isEqualByComparingTo(expectedSpent);

        LocalDateTime jdbc42EvaluatedAt = jdbcTemplate.queryForObject(
                "SELECT last_evaluated_at FROM budgets WHERE id = ?",
                (rs, rowNum) -> rs.getObject("last_evaluated_at", LocalDateTime.class),
                budgetId.toString());
        assertThat(jdbc42EvaluatedAt).isEqualTo(expectedEvaluatedAt);
        assertThat(LocalDateTime.parse((String) row.get("evaluated_at_str"))).isEqualTo(expectedEvaluatedAt);

        Integer actualAlertCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM alerts WHERE budget_id = ?",
                Integer.class,
                budgetId.toString());
        assertThat(actualAlertCount).isEqualTo(expectedAlertCount);
    }

    private void cleanupBudgetAndAlertsById(UUID budgetId) {
        if (budgetId == null) {
            return;
        }
        jdbcTemplate.update("DELETE FROM alerts WHERE budget_id = ?", budgetId.toString());
        jdbcTemplate.update("DELETE FROM budgets WHERE id = ?", budgetId.toString());

        Integer remainingAlerts = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM alerts WHERE budget_id = ?",
                Integer.class,
                budgetId.toString());
        Integer remainingBudgets = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM budgets WHERE id = ?",
                Integer.class,
                budgetId.toString());
        assertThat(remainingAlerts).isZero();
        assertThat(remainingBudgets).isZero();
    }

    private TransactionTemplate newRepeatableReadTemplate(int propagationBehavior) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(propagationBehavior);
        template.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        return template;
    }

    private TransactionTemplate newReadOnlyTemplate() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        template.setReadOnly(true);
        return template;
    }

    private static void assertApprovedJdbcEndpoint(String jdbcUrl, String sourceLabel) {
        if (jdbcUrl == null || !jdbcUrl.startsWith(APPROVED_ENDPOINT_PREFIX)) {
            throw new IllegalStateException(
                    "Fail-fast safety guard rejected " + sourceLabel + ": '" + jdbcUrl + "'");
        }
        String suffix = jdbcUrl.substring(APPROVED_ENDPOINT_PREFIX.length());
        if (!suffix.isEmpty() && !suffix.startsWith("?")) {
            throw new IllegalStateException(
                    "Fail-fast safety guard rejected " + sourceLabel + " database name: '" + jdbcUrl + "'");
        }
    }

    static final class IsolatedRollbackDatabaseInitializer
            implements ApplicationContextInitializer<ConfigurableApplicationContext> {

        @Override
        public void initialize(ConfigurableApplicationContext applicationContext) {
            ConfigurableEnvironment env = applicationContext.getEnvironment();
            if (!Arrays.asList(env.getActiveProfiles()).contains("mysql-rollback")) {
                throw new IllegalStateException(
                        "Pre-datasource guard rejected execution: 'mysql-rollback' profile must be active");
            }

            assertApprovedJdbcEndpoint(
                    env.getProperty("spring.datasource.url"),
                    "Environment spring.datasource.url");

            String username = env.getProperty("spring.datasource.username");
            String password = env.getProperty("spring.datasource.password");
            if (username == null || username.isBlank() || password == null || password.isBlank()) {
                throw new IllegalStateException(
                        "Pre-datasource guard rejected execution: ROLLBACK_MYSQL_USER and ROLLBACK_MYSQL_PASSWORD must be set");
            }
            if ("alert_svc".equalsIgnoreCase(username) || "root".equalsIgnoreCase(username)) {
                throw new IllegalStateException(
                        "Pre-datasource guard rejected execution: application or root database username is disallowed");
            }

            Boolean flywayEnabled = env.getProperty("spring.flyway.enabled", Boolean.class, Boolean.FALSE);
            String ddlAuto = env.getProperty("spring.jpa.hibernate.ddl-auto");
            String hibernateTimeZone = env.getProperty("spring.jpa.properties.hibernate.jdbc.time_zone");
            Boolean directJavaTimeJdbc = env.getProperty(
                    "spring.jpa.properties.hibernate.type.java_time_use_direct_jdbc",
                    Boolean.class,
                    Boolean.FALSE);
            if (!Boolean.TRUE.equals(flywayEnabled)
                    || !"validate".equalsIgnoreCase(ddlAuto)
                    || !"UTC".equalsIgnoreCase(hibernateTimeZone)
                    || !Boolean.TRUE.equals(directJavaTimeJdbc)) {
                throw new IllegalStateException(
                        "Pre-datasource guard rejected execution: Flyway enabled, ddl-auto validate, "
                                + "hibernate.jdbc.time_zone=UTC, and java_time_use_direct_jdbc=true are required");
            }

            String expenseServiceUrl = env.getProperty("services.expense-service.url");
            if (!EXPECTED_EXPENSE_SERVICE_URL.equals(expenseServiceUrl)) {
                throw new IllegalStateException(
                        "Pre-datasource guard rejected execution: external expense-service URL must remain isolated ("
                                + expenseServiceUrl + ")");
            }
        }
    }

    private static final class IntentionalRollbackException extends RuntimeException {
        private IntentionalRollbackException(String detail) {
            super("Deliberate rollback check: " + detail);
        }
    }
}
