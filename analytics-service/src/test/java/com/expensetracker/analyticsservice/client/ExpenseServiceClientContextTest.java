package com.expensetracker.analyticsservice.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.expensetracker.analyticsservice.config.ExpenseClientConfig;
import com.expensetracker.analyticsservice.config.ExpenseClientProperties;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest(classes = {ExpenseClientConfig.class, ExpenseServiceClient.class})
@TestPropertySource(properties = {
        "services.expense-service.url=http://expense-service:8082",
        "services.expense-service.connect-timeout=2s",
        "services.expense-service.read-timeout=3s",
        "internal.service-secret=test-internal-secret"
})
class ExpenseServiceClientContextTest {

    @Autowired
    private ExpenseServiceClient expenseServiceClient;

    @Test
    @DisplayName("ExpenseServiceClient is instantiated and autowired with configured timeouts in Spring context")
    void expenseServiceClient_isInstantiatedAndConfiguredBySpringContext() {
        assertThat(expenseServiceClient).isNotNull();
        assertThat(expenseServiceClient.getConnectTimeout()).isEqualTo(Duration.ofSeconds(2));
        assertThat(expenseServiceClient.getReadTimeout()).isEqualTo(Duration.ofSeconds(3));
    }

    @Test
    @DisplayName("ApplicationContextRunner resolves @Autowired constructor without ambiguity")
    void expenseServiceClient_whenMultipleConstructorsPresent_resolvesAutowiredConstructorViaContextRunner() {
        new ApplicationContextRunner()
                .withUserConfiguration(ExpenseClientConfig.class, ExpenseServiceClient.class)
                .withPropertyValues(
                        "services.expense-service.url=http://expense-service:8082",
                        "services.expense-service.connect-timeout=2500ms",
                        "services.expense-service.read-timeout=3500ms",
                        "internal.service-secret=custom-secret"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(ExpenseServiceClient.class);
                    ExpenseServiceClient client = context.getBean(ExpenseServiceClient.class);
                    assertThat(client.getConnectTimeout()).isEqualTo(Duration.ofMillis(2500));
                    assertThat(client.getReadTimeout()).isEqualTo(Duration.ofMillis(3500));
                });
    }
}
