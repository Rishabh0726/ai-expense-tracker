package com.expensetracker.analyticsservice.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.expensetracker.analyticsservice.config.ExpenseClientConfig;
import com.expensetracker.analyticsservice.config.GeminiClientConfig;
import com.expensetracker.analyticsservice.config.GeminiProperties;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(classes = {
        ExpenseClientConfig.class,
        ExpenseServiceClient.class,
        GeminiClientConfig.class,
        GeminiClient.class,
        JsonMapper.class
})
@TestPropertySource(properties = {
        "services.expense-service.url=http://expense-service:8082",
        "internal.service-secret=test-secret",
        "gemini.api-url=https://generativelanguage.googleapis.com",
        "gemini.model=gemini-3.8-flash",
        "gemini.api-key=",
        "gemini.connect-timeout=4s",
        "gemini.read-timeout=25s"
})
class GeminiClientContextTest {

    @Autowired
    private GeminiClient geminiClient;

    @Autowired
    private ExpenseServiceClient expenseServiceClient;

    @Autowired
    private GeminiProperties geminiProperties;

    @Test
    @DisplayName("GeminiClient and ExpenseServiceClient are instantiated without RestClient bean conflict")
    void contextLoads_bothClientsInstantiated() {
        assertThat(geminiClient).isNotNull();
        assertThat(expenseServiceClient).isNotNull();
        assertThat(geminiProperties.hasValidApiKey()).isFalse();
    }

    @Test
    @DisplayName("GeminiProperties binds non-default timeout values correctly")
    void geminiProperties_bindsNonDefaultTimeouts() {
        assertThat(geminiProperties.connectTimeout()).isEqualTo(Duration.ofSeconds(4));
        assertThat(geminiProperties.readTimeout()).isEqualTo(Duration.ofSeconds(25));
    }

    @Test
    @DisplayName("ApplicationContextRunner resolves GeminiClient bean cleanly even without API key")
    void applicationContextRunner_resolvesCleanly() {
        new ApplicationContextRunner()
                .withUserConfiguration(
                        ExpenseClientConfig.class,
                        ExpenseServiceClient.class,
                        GeminiClientConfig.class,
                        GeminiClient.class,
                        JsonMapper.class
                )
                .withPropertyValues(
                        "services.expense-service.url=http://expense-service:8082",
                        "internal.service-secret=test-secret",
                        "gemini.api-url=https://generativelanguage.googleapis.com",
                        "gemini.model=gemini-3.8-flash"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(GeminiClient.class);
                    assertThat(context).hasSingleBean(ExpenseServiceClient.class);
                });
    }
}
