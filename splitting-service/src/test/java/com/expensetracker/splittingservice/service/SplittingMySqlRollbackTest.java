package com.expensetracker.splittingservice.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.expensetracker.splittingservice.dto.ParticipantSplit;
import com.expensetracker.splittingservice.entity.ExpenseGroup;
import com.expensetracker.splittingservice.entity.ExpenseSplit;
import com.expensetracker.splittingservice.entity.GroupMember;
import com.expensetracker.splittingservice.entity.SharedExpense;
import com.expensetracker.splittingservice.repository.ExpenseSplitRepository;
import com.expensetracker.splittingservice.repository.GroupMemberRepository;
import com.expensetracker.splittingservice.repository.GroupRepository;
import com.expensetracker.splittingservice.repository.SharedExpenseRepository;
import com.expensetracker.splittingservice.service.GroupPersistenceService.PersistedSharedExpense;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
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
@ContextConfiguration(initializers = SplittingMySqlRollbackTest.IsolatedRollbackDatabaseInitializer.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SplittingMySqlRollbackTest {

    private static final String APPROVED_ENDPOINT_PREFIX = "jdbc:mysql://127.0.0.1:3308/splitting_rollback_test";
    private static final String APPROVED_DATABASE_NAME = "splitting_rollback_test";
    private static final String EXPECTED_USER_SERVICE_URL = "http://127.0.0.1:0";
    private static final BigDecimal EXPENSE_AMOUNT = new BigDecimal("1000.00");

    private final GroupPersistenceService groupPersistenceService;
    private final EqualSplitCalculator equalSplitCalculator;
    private final GroupRepository groupRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final SharedExpenseRepository sharedExpenseRepository;
    private final ExpenseSplitRepository expenseSplitRepository;
    private final PlatformTransactionManager transactionManager;
    private final EntityManager entityManager;
    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;
    private final Clock clock;
    private final String configuredDatasourceUrl;

    private UUID committedGroupId;
    private List<UUID> sortedMemberUserIds;
    private List<UUID> committedMemberRowIds;

    @Autowired
    SplittingMySqlRollbackTest(
            GroupPersistenceService groupPersistenceService,
            EqualSplitCalculator equalSplitCalculator,
            GroupRepository groupRepository,
            GroupMemberRepository groupMemberRepository,
            SharedExpenseRepository sharedExpenseRepository,
            ExpenseSplitRepository expenseSplitRepository,
            PlatformTransactionManager transactionManager,
            EntityManager entityManager,
            JdbcTemplate jdbcTemplate,
            DataSource dataSource,
            Clock clock,
            @Value("${spring.datasource.url}") String configuredDatasourceUrl) {
        this.groupPersistenceService = groupPersistenceService;
        this.equalSplitCalculator = equalSplitCalculator;
        this.groupRepository = groupRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.sharedExpenseRepository = sharedExpenseRepository;
        this.expenseSplitRepository = expenseSplitRepository;
        this.transactionManager = transactionManager;
        this.entityManager = entityManager;
        this.jdbcTemplate = jdbcTemplate;
        this.dataSource = dataSource;
        this.clock = clock;
        this.configuredDatasourceUrl = configuredDatasourceUrl;
    }

    @BeforeAll
    void verifyDatabaseAndPrepareCommittedFixtures() throws SQLException {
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

        sortedMemberUserIds = Stream.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID())
                .sorted(Comparator.comparing(UUID::toString))
                .toList();

        TransactionTemplate fixtureTx = new TransactionTemplate(transactionManager);
        fixtureTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        fixtureTx.executeWithoutResult(status -> {
            ExpenseGroup group = groupPersistenceService.createGroupWithCreator(
                    "Rollback Fixture Group " + UUID.randomUUID(),
                    sortedMemberUserIds.get(0),
                    clock);
            committedGroupId = group.getId();

            GroupMember memberTwo = groupPersistenceService.addMember(
                    committedGroupId, sortedMemberUserIds.get(1), clock);
            GroupMember memberThree = groupPersistenceService.addMember(
                    committedGroupId, sortedMemberUserIds.get(2), clock);

            GroupMember creatorMembership = groupMemberRepository
                    .findByGroupIdAndUserId(committedGroupId, sortedMemberUserIds.get(0))
                    .orElseThrow();
            committedMemberRowIds = List.of(
                    creatorMembership.getId(),
                    memberTwo.getId(),
                    memberThree.getId());
            entityManager.flush();
        });

        Integer persistedGroupCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM expense_groups WHERE id = ?",
                Integer.class,
                committedGroupId.toString());
        Integer persistedMemberCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM group_members WHERE group_id = ?",
                Integer.class,
                committedGroupId.toString());
        assertThat(persistedGroupCount).isEqualTo(1);
        assertThat(persistedMemberCount).isEqualTo(3);
    }

    @AfterAll
    void cleanupCommittedGroupFixtures() {
        if (committedGroupId == null) {
            return;
        }
        if (committedMemberRowIds != null && !committedMemberRowIds.isEmpty()) {
            for (UUID memberRowId : committedMemberRowIds) {
                jdbcTemplate.update("DELETE FROM group_members WHERE id = ?", memberRowId.toString());
            }
        }
        jdbcTemplate.update("DELETE FROM expense_groups WHERE id = ?", committedGroupId.toString());

        Integer remainingGroups = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM expense_groups WHERE id = ?",
                Integer.class,
                committedGroupId.toString());
        Integer remainingMembers = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM group_members WHERE group_id = ?",
                Integer.class,
                committedGroupId.toString());
        Integer remainingExpenses = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM shared_expenses WHERE group_id = ?",
                Integer.class,
                committedGroupId.toString());
        assertThat(remainingGroups).isZero();
        assertThat(remainingMembers).isZero();
        assertThat(remainingExpenses).isZero();
    }

    @Test
    void createSharedExpenseWithSplits_intentionalExceptionBeforeCommit_rollsBackParentAndAllSplitsAtomically() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

        UUID payerId = sortedMemberUserIds.get(0);
        List<ParticipantSplit> expectedSplits = calculateAndVerifyLexicographicalSplits();

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        AtomicReference<UUID> capturedExpenseId = new AtomicReference<>();

        assertThatThrownBy(() -> txTemplate.executeWithoutResult(status -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            assertThat(status.isNewTransaction()).isTrue();

            PersistedSharedExpense persisted = groupPersistenceService.createSharedExpenseWithSplits(
                    committedGroupId,
                    payerId,
                    "Rollback Atomic Dinner",
                    EXPENSE_AMOUNT,
                    LocalDate.of(2026, 11, 25),
                    expectedSplits,
                    clock);

            UUID expenseId = persisted.expense().getId();
            assertThat(expenseId).isNotNull();
            assertThat(persisted.splits()).hasSize(3);
            capturedExpenseId.set(expenseId);

            entityManager.flush();
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
            assertThat(status.isCompleted()).isFalse();

            Number parentCountNative = (Number) entityManager
                    .createNativeQuery("SELECT COUNT(*) FROM shared_expenses WHERE id = :id")
                    .setParameter("id", expenseId.toString())
                    .getSingleResult();
            Number splitCountNative = (Number) entityManager
                    .createNativeQuery("SELECT COUNT(*) FROM expense_splits WHERE shared_expense_id = :id")
                    .setParameter("id", expenseId.toString())
                    .getSingleResult();
            assertThat(parentCountNative.longValue()).isEqualTo(1L);
            assertThat(splitCountNative.longValue()).isEqualTo(3L);

            BigDecimal inTxSplitSum = jdbcTemplate.queryForObject(
                    "SELECT COALESCE(SUM(amount_owed), 0.00) FROM expense_splits WHERE shared_expense_id = ?",
                    BigDecimal.class,
                    expenseId.toString());
            assertThat(inTxSplitSum).isEqualByComparingTo(EXPENSE_AMOUNT);

            throw new IntentionalRollbackException("Simulated failure before commit");
        }))
                .isInstanceOf(IntentionalRollbackException.class)
                .hasMessage("Deliberate rollback check: Simulated failure before commit");

        UUID rolledBackExpenseId = capturedExpenseId.get();
        assertThat(rolledBackExpenseId).isNotNull();
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

        TransactionTemplate independentReadTx = new TransactionTemplate(transactionManager);
        independentReadTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        independentReadTx.setReadOnly(true);
        independentReadTx.executeWithoutResult(status -> {
            Integer parentById = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM shared_expenses WHERE id = ?",
                    Integer.class,
                    rolledBackExpenseId.toString());
            Integer splitsByExpenseId = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM expense_splits WHERE shared_expense_id = ?",
                    Integer.class,
                    rolledBackExpenseId.toString());
            Integer groupCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM expense_groups WHERE id = ?",
                    Integer.class,
                    committedGroupId.toString());
            Integer memberCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM group_members WHERE group_id = ?",
                    Integer.class,
                    committedGroupId.toString());

            assertThat(parentById).isZero();
            assertThat(splitsByExpenseId).isZero();
            assertThat(groupCount).isEqualTo(1);
            assertThat(memberCount).isEqualTo(3);
        });

        assertThat(sharedExpenseRepository.findById(rolledBackExpenseId)).isEmpty();
        assertThat(expenseSplitRepository.findBySharedExpenseId(rolledBackExpenseId)).isEmpty();
        assertThat(groupRepository.findById(committedGroupId)).isPresent();
        assertThat(groupMemberRepository.countByGroupId(committedGroupId)).isEqualTo(3L);
    }

    @Test
    void createSharedExpenseWithSplits_normalCompletion_commitsParentAndAllSplitsAtomicallyControl() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

        UUID payerId = sortedMemberUserIds.get(0);
        List<ParticipantSplit> expectedSplits = calculateAndVerifyLexicographicalSplits();

        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        UUID committedExpenseId = null;

        try {
            LocalDateTime utcBefore = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
            PersistedSharedExpense committedResult = txTemplate.execute(status -> {
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                assertThat(status.isNewTransaction()).isTrue();

                PersistedSharedExpense persisted = groupPersistenceService.createSharedExpenseWithSplits(
                        committedGroupId,
                        payerId,
                        "Control Committed Dinner",
                        EXPENSE_AMOUNT,
                        LocalDate.of(2026, 11, 25),
                        expectedSplits,
                        clock);
                entityManager.flush();
                return persisted;
            });
            LocalDateTime utcAfter = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS).plusSeconds(2);

            assertThat(committedResult).isNotNull();
            committedExpenseId = committedResult.expense().getId();
            LocalDateTime entityCreatedAt = committedResult.expense().getCreatedAt();
            assertThat(committedExpenseId).isNotNull();
            assertThat(entityCreatedAt).isNotNull();
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();

            Integer parentCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM shared_expenses WHERE id = ?",
                    Integer.class,
                    committedExpenseId.toString());
            Integer splitCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM expense_splits WHERE shared_expense_id = ?",
                    Integer.class,
                    committedExpenseId.toString());
            assertThat(parentCount).isEqualTo(1);
            assertThat(splitCount).isEqualTo(3);

            Map<String, Object> parentRow = jdbcTemplate.queryForMap(
                    "SELECT group_id, paid_by, title, total_amount, split_type, "
                            + "DATE_FORMAT(created_at, '%Y-%m-%dT%H:%i:%s') AS created_at_str "
                            + "FROM shared_expenses WHERE id = ?",
                    committedExpenseId.toString());
            assertThat(parentRow.get("group_id")).isEqualTo(committedGroupId.toString());
            assertThat(parentRow.get("paid_by")).isEqualTo(payerId.toString());
            assertThat(parentRow.get("title")).isEqualTo("Control Committed Dinner");
            assertThat((BigDecimal) parentRow.get("total_amount")).isEqualByComparingTo(EXPENSE_AMOUNT);
            assertThat(((BigDecimal) parentRow.get("total_amount")).scale()).isEqualTo(2);
            assertThat(parentRow.get("split_type")).isEqualTo("EQUAL");

            LocalDateTime rawCreatedAt = LocalDateTime.parse((String) parentRow.get("created_at_str"));
            LocalDateTime jdbc42CreatedAt = jdbcTemplate.queryForObject(
                    "SELECT created_at FROM shared_expenses WHERE id = ?",
                    (rs, rowNum) -> rs.getObject("created_at", LocalDateTime.class),
                    committedExpenseId.toString());
            assertThat(jdbc42CreatedAt).isEqualTo(rawCreatedAt);
            assertThat(rawCreatedAt).isBetween(utcBefore, utcAfter);
            assertThat(Duration.between(entityCreatedAt, rawCreatedAt).abs())
                    .isLessThanOrEqualTo(Duration.ofSeconds(1));

            List<Map<String, Object>> splitRows = jdbcTemplate.queryForList(
                    "SELECT user_id, amount_owed FROM expense_splits WHERE shared_expense_id = ?",
                    committedExpenseId.toString());
            assertThat(splitRows).hasSize(3);

            Map<String, BigDecimal> persistedSharesByUser = new HashMap<>();
            for (Map<String, Object> row : splitRows) {
                BigDecimal amountOwed = (BigDecimal) row.get("amount_owed");
                assertThat(amountOwed.scale()).isEqualTo(2);
                persistedSharesByUser.put((String) row.get("user_id"), amountOwed);
            }

            assertThat(persistedSharesByUser.keySet()).containsExactlyInAnyOrder(
                    sortedMemberUserIds.get(0).toString(),
                    sortedMemberUserIds.get(1).toString(),
                    sortedMemberUserIds.get(2).toString());
            assertThat(persistedSharesByUser.get(sortedMemberUserIds.get(0).toString()))
                    .isEqualByComparingTo("333.34");
            assertThat(persistedSharesByUser.get(sortedMemberUserIds.get(1).toString()))
                    .isEqualByComparingTo("333.33");
            assertThat(persistedSharesByUser.get(sortedMemberUserIds.get(2).toString()))
                    .isEqualByComparingTo("333.33");

            BigDecimal postCommitSum = jdbcTemplate.queryForObject(
                    "SELECT SUM(amount_owed) FROM expense_splits WHERE shared_expense_id = ?",
                    BigDecimal.class,
                    committedExpenseId.toString());
            assertThat(postCommitSum).isEqualByComparingTo(EXPENSE_AMOUNT);

            Optional<SharedExpense> repoExpense = sharedExpenseRepository.findById(committedExpenseId);
            List<ExpenseSplit> repoSplits = expenseSplitRepository.findBySharedExpenseId(committedExpenseId);
            assertThat(repoExpense).isPresent();
            assertThat(repoExpense.get().getGroupId()).isEqualTo(committedGroupId);
            assertThat(repoExpense.get().getPaidBy()).isEqualTo(payerId);
            assertThat(repoSplits).hasSize(3);
        } finally {
            if (committedExpenseId != null) {
                jdbcTemplate.update(
                        "DELETE FROM expense_splits WHERE shared_expense_id = ?",
                        committedExpenseId.toString());
                jdbcTemplate.update(
                        "DELETE FROM shared_expenses WHERE id = ?",
                        committedExpenseId.toString());
                Integer remainingSplits = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM expense_splits WHERE shared_expense_id = ?",
                        Integer.class,
                        committedExpenseId.toString());
                Integer remainingParent = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM shared_expenses WHERE id = ?",
                        Integer.class,
                        committedExpenseId.toString());
                assertThat(remainingSplits).isZero();
                assertThat(remainingParent).isZero();
            }
        }
    }

    private List<ParticipantSplit> calculateAndVerifyLexicographicalSplits() {
        List<ParticipantSplit> splits = equalSplitCalculator.calculateEqualSplit(EXPENSE_AMOUNT, sortedMemberUserIds);
        assertThat(splits).hasSize(3);
        assertThat(splits.get(0).userId()).isEqualTo(sortedMemberUserIds.get(0));
        assertThat(splits.get(0).amountOwed()).isEqualByComparingTo("333.34");
        assertThat(splits.get(1).userId()).isEqualTo(sortedMemberUserIds.get(1));
        assertThat(splits.get(1).amountOwed()).isEqualByComparingTo("333.33");
        assertThat(splits.get(2).userId()).isEqualTo(sortedMemberUserIds.get(2));
        assertThat(splits.get(2).amountOwed()).isEqualByComparingTo("333.33");
        return splits;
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
            if ("splitting_svc".equalsIgnoreCase(username) || "root".equalsIgnoreCase(username)) {
                throw new IllegalStateException(
                        "Pre-datasource guard rejected execution: application or root database username is disallowed");
            }

            Boolean flywayEnabled = env.getProperty("spring.flyway.enabled", Boolean.class, Boolean.FALSE);
            String ddlAuto = env.getProperty("spring.jpa.hibernate.ddl-auto");
            if (!Boolean.TRUE.equals(flywayEnabled) || !"validate".equalsIgnoreCase(ddlAuto)) {
                throw new IllegalStateException(
                        "Pre-datasource guard rejected execution: Flyway must be enabled and ddl-auto must be validate");
            }

            String userServiceUrl = env.getProperty("services.user-service.url");
            if (!EXPECTED_USER_SERVICE_URL.equals(userServiceUrl)) {
                throw new IllegalStateException(
                        "Pre-datasource guard rejected execution: external user-service URL must remain isolated ("
                                + userServiceUrl + ")");
            }
        }
    }

    private static final class IntentionalRollbackException extends RuntimeException {
        private IntentionalRollbackException(String detail) {
            super("Deliberate rollback check: " + detail);
        }
    }
}
