package example;

import org.fit4j.annotation.FIT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

@FIT
@Import(UnselectedIntegrationsConsumerTest.TestApplication.class)
class UnselectedIntegrationsConsumerTest {
    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void configuredDockerEndpointIsUnavailable() {
        assertEquals("tcp://127.0.0.1:1", System.getenv("DOCKER_HOST"));

        assertThrows(IOException.class, () -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress("127.0.0.1", 1), 250);
            }
        });
    }

    @Test
    void keepsUnselectedIntegrationInfrastructureInactive() {
        assertIntegrationBeanAbsent("dockerContainerNetwork");
        assertIntegrationBeanAbsent("embeddedRedisServer");
        assertIntegrationBeanAbsent("embeddedPostgresServer");
        assertIntegrationBeanAbsent("amazonDynamoDBEmbedded");
        assertIntegrationBeanAbsent("kafkaMessageTracker");
    }

    private void assertIntegrationBeanAbsent(String beanName) {
        assertFalse(
            applicationContext.containsBean(beanName),
            () -> "Unselected integration bean was registered: " + beanName
        );
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }
}
