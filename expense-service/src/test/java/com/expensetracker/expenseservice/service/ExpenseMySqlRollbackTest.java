package com.expensetracker.expenseservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expensetracker.expenseservice.client.AlertServiceClient;
import com.expensetracker.expenseservice.dto.ExpenseRequest;
import com.expensetracker.expenseservice.entity.Expense;
import com.expensetracker.expenseservice.entity.ExpenseCategory;
import com.expensetracker.expenseservice.repository.ExpenseRepository;
import com.expensetracker.expenseservice.service.ExpensePersistenceService.PersistedExpenseResult;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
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
@ContextConfiguration(initializers = ExpenseMySqlRollbackTest.IsolatedRollbackDatabaseInitializer.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ExpenseMySqlRollbackTest {

    private static final String APPROVED_ENDPOINT_PREFIX = "jdbc:mysql://127.0.0.1:3308/expenses_rollback_test";
    private static final String APPROVED_DATABASE_NAME = "expenses_rollback_test";
    private static final String EXPECTED_ALERT_SERVICE_URL = "http://127.0.0.1:0";

    private final ExpensePersistenceService expensePersistenceService;
    private final ExpenseRepository expenseRepository;
    private final AlertServiceClient alertServiceClient;
    private final PlatformTransactionManager transactionManager;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;
    private final String configuredDatasourceUrl;

    @Autowired
    ExpenseMySqlRollbackTest(
            ExpensePersistenceService expensePersistenceService,
            ExpenseRepository expenseRepository,
            AlertServiceClient alertServiceClient,
            PlatformTransactionManager transactionManager,
            EntityManager entityManager,
            JdbcTemplate jdbcTemplate,
            DataSource dataSource,
            @Value("${spring.datasource.url}") String configuredDatasourceUrl) {
        this.expensePersistenceService = expensePersistenceService;
        this.expenseRepository = expenseRepository;
        this.alertServiceClient = alertServiceClient;
        this.transactionManager = transactionManager;
        this.entityManager = entityManager;
        this.jdbcTemplate = jdbcTemplate;
        this.dataSource = dataSource;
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

        if (alertServiceClient.isEnabled()) {
            throw new IllegalStateException(
                    "Fail-fast safety guard rejected execution: alert service integration must be disabled");
        }
    }

    @Test
    void createAndComputeScopes_intentionalExceptionBeforeCommit_rollsBackPersistedExpense() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

        UUID syntheticUserId = UUID.randomUUID();
        ExpenseRequest request = new ExpenseRequest(
                "Rollback Probe Dinner",
                new BigDecimal("543.21"),
                ExpenseCategory.FOOD,
                "Real MySQL rollback verification",
                LocalDate.of(2026, 11, 22)
        );

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        AtomicReference<UUID> capturedExpenseId = new AtomicReference<>();

        assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            assertThat(status.isNewTransaction()).isTrue();

            PersistedExpenseResult result = expensePersistenceService.createAndComputeScopes(syntheticUserId, request);
            UUID expenseId = result.response().id();
            assertThat(expenseId).isNotNull();
            capturedExpenseId.set(expenseId);

            entityManager.flush();
            assertThat(status.isCompleted()).isFalse();

            Number entityQueryCount = (Number) entityManager
                    .createNativeQuery("SELECT COUNT(*) FROM expenses WHERE id = :id")
                    .setParameter("id", expenseId.toString())
                    .getSingleResult();
            assertThat(entityQueryCount.longValue()).isEqualTo(1L);

            Integer jdbcInTxCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM expenses WHERE id = ?",
                    Integer.class,
                    expenseId.toString());
            assertThat(jdbcInTxCount).isEqualTo(1);

            throw new IntentionalRollbackException("Simulated failure before commit");
        }))
                .isInstanceOf(IntentionalRollbackException.class)
                .hasMessage("Deliberate rollback check: Simulated failure before commit");

        UUID rolledBackId = capturedExpenseId.get();
        assertThat(rolledBackId).isNotNull();
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

        TransactionTemplate independentReadTx = new TransactionTemplate(transactionManager);
        independentReadTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        independentReadTx.setReadOnly(true);
        independentReadTx.executeWithoutResult(status -> {
            Integer postRollbackById = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM expenses WHERE id = ?",
                    Integer.class,
                    rolledBackId.toString());
            Integer postRollbackByUser = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM expenses WHERE user_id = ?",
                    Integer.class,
                    syntheticUserId.toString());
            assertThat(postRollbackById).isZero();
            assertThat(postRollbackByUser).isZero();
        });

        Optional<Expense> repoLookup = expenseRepository.findById(rolledBackId);
        assertThat(repoLookup).isEmpty();
    }

    @Test
    void createAndComputeScopes_normalCompletion_commitsPersistedExpenseControl() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

        UUID syntheticUserId = UUID.randomUUID();
        ExpenseRequest request = new ExpenseRequest(
                "Control Committed Lunch",
                new BigDecimal("321.45"),
                ExpenseCategory.FOOD,
                "Real MySQL commit control",
                LocalDate.of(2026, 11, 22)
        );

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        UUID committedId = null;

        try {
            LocalDateTime utcBefore = LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
            PersistedExpenseResult committedResult = txTemplate.execute(status -> {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                assertThat(status.isNewTransaction()).isTrue();

                PersistedExpenseResult result =
                        expensePersistenceService.createAndComputeScopes(syntheticUserId, request);
                entityManager.flush();
                return result;
            });
            LocalDateTime utcAfter = LocalDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS).plusSeconds(2);

            assertThat(committedResult).isNotNull();
            committedId = committedResult.response().id();
            LocalDateTime entityCreatedAt = committedResult.response().createdAt();
            assertThat(committedId).isNotNull();
            assertThat(entityCreatedAt).isNotNull();
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

            Integer postCommitCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM expenses WHERE id = ?",
                    Integer.class,
                    committedId.toString());
            assertThat(postCommitCount).isEqualTo(1);

            Map<String, Object> row = jdbcTemplate.queryForMap(
                    "SELECT user_id, title, amount, category, "
                            + "DATE_FORMAT(created_at, '%Y-%m-%dT%H:%i:%s') AS created_at_str, "
                            + "DATE_FORMAT(updated_at, '%Y-%m-%dT%H:%i:%s') AS updated_at_str "
                            + "FROM expenses WHERE id = ?",
                    committedId.toString());
            assertThat(row.get("user_id")).isEqualTo(syntheticUserId.toString());
            assertThat(row.get("title")).isEqualTo("Control Committed Lunch");
            assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("321.45");
            assertThat(row.get("category")).isEqualTo("FOOD");

            LocalDateTime rawCreatedAt = LocalDateTime.parse((String) row.get("created_at_str"));
            LocalDateTime rawUpdatedAt = LocalDateTime.parse((String) row.get("updated_at_str"));
            LocalDateTime jdbc42CreatedAt = jdbcTemplate.queryForObject(
                    "SELECT created_at FROM expenses WHERE id = ?",
                    (rs, rowNum) -> rs.getObject("created_at", LocalDateTime.class),
                    committedId.toString());
            assertThat(jdbc42CreatedAt).isEqualTo(rawCreatedAt);
            assertThat(rawUpdatedAt).isEqualTo(rawCreatedAt);
            assertThat(rawCreatedAt).isBetween(utcBefore, utcAfter);
            assertThat(Duration.between(entityCreatedAt, rawCreatedAt).abs())
                    .isLessThanOrEqualTo(Duration.ofSeconds(1));

            Optional<Expense> repoLookup = expenseRepository.findById(committedId);
            assertThat(repoLookup).isPresent();
            assertThat(repoLookup.get().getUserId()).isEqualTo(syntheticUserId);
            assertThat(repoLookup.get().getAmount()).isEqualByComparingTo("321.45");
            assertThat(repoLookup.get().getCategory()).isEqualTo(ExpenseCategory.FOOD);
        } finally {
            if (committedId != null) {
                jdbcTemplate.update("DELETE FROM expenses WHERE id = ?", committedId.toString());
                Integer remaining = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM expenses WHERE id = ?",
                        Integer.class,
                        committedId.toString());
                assertThat(remaining).isZero();
            }
        }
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
            if ("expense_svc".equalsIgnoreCase(username) || "root".equalsIgnoreCase(username)) {
                throw new IllegalStateException(
                        "Pre-datasource guard rejected execution: application or root database username is disallowed");
            }

            Boolean flywayEnabled = env.getProperty("spring.flyway.enabled", Boolean.class, Boolean.FALSE);
            String ddlAuto = env.getProperty("spring.jpa.hibernate.ddl-auto");
            String hibernateTimeZone = env.getProperty("spring.jpa.properties.hibernate.jdbc.time_zone");
            if (!Boolean.TRUE.equals(flywayEnabled)
                    || !"validate".equalsIgnoreCase(ddlAuto)
                    || !"UTC".equalsIgnoreCase(hibernateTimeZone)) {
                throw new IllegalStateException(
                        "Pre-datasource guard rejected execution: Flyway must be enabled, ddl-auto validate, and hibernate.jdbc.time_zone UTC");
            }

            Boolean alertEnabled = env.getProperty("services.alert-service.enabled", Boolean.class, Boolean.TRUE);
            String alertServiceUrl = env.getProperty("services.alert-service.url");
            if (Boolean.TRUE.equals(alertEnabled) || !EXPECTED_ALERT_SERVICE_URL.equals(alertServiceUrl)) {
                throw new IllegalStateException(
                        "Pre-datasource guard rejected execution: external alert-service integration must remain disabled and isolated");
            }
        }
    }

    private static final class IntentionalRollbackException extends RuntimeException {
        private IntentionalRollbackException(String detail) {
            super("Deliberate rollback check: " + detail);
        }
    }
}
