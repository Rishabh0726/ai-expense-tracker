package com.expensetracker.expenseservice.client;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest(classes = AlertServiceClient.class)
@TestPropertySource(properties = {
        "services.alert-service.url=http://alert-service:8085",
        "internal.service-secret=test-internal-secret",
        "services.alert-service.enabled=false"
})
class AlertServiceClientContextTest {

    @Autowired
    private AlertServiceClient alertServiceClient;

    @Test
    void alertServiceClient_isInstantiatedAndConfiguredBySpringContext() {
        assertThat(alertServiceClient).isNotNull();
        assertThat(alertServiceClient.isEnabled()).isFalse();
        assertThat(alertServiceClient.getConnectTimeout()).isNotNull();
        assertThat(alertServiceClient.getReadTimeout()).isNotNull();
    }

    @Test
    void alertServiceClient_whenMultipleConstructorsPresent_resolvesAutowiredConstructorViaContextRunner() {
        new ApplicationContextRunner()
                .withUserConfiguration(AlertServiceClient.class)
                .withPropertyValues(
                        "services.alert-service.url=http://alert-service:8085",
                        "internal.service-secret=custom-secret",
                        "services.alert-service.enabled=true"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(AlertServiceClient.class);
                    AlertServiceClient client = context.getBean(AlertServiceClient.class);
                    assertThat(client.isEnabled()).isTrue();
                });
    }
}
