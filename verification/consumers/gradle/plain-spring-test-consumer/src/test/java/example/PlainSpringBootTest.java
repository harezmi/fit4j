package example;

import org.fit4j.context.Fit4jTestExecutionRegistry;
import org.fit4j.async.AsyncTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(
    classes = PlainSpringBootTest.TestApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE
)
class PlainSpringBootTest {
    private static final List<String> FIT4J_INFRASTRUCTURE_BEANS = List.of(
        "httpServer",
        "dockerContainerNetwork",
        "embeddedRedisServer",
        "embeddedPostgresServer",
        "amazonDynamoDBEmbedded",
        "kafkaMessageTracker",
        "mockServiceCallTracker",
        "mockWebServerProperties",
        "testScope"
    );

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private Environment environment;

    @Test
    void keepsFit4jInactiveWithoutFitOrItAnnotation() {
        assertTrue(applicationContext.getBeansOfType(AsyncTestSupport.class).isEmpty());
        FIT4J_INFRASTRUCTURE_BEANS.forEach(this::assertBeanAbsent);

        assertNull(environment.getProperty("fit4j.testClass.name"));
        assertNull(environment.getProperty("fit4j.testClass.isFunctionalIntegrationTest"));
        assertNull(Fit4jTestExecutionRegistry.INSTANCE.currentExecutionId());
        assertNull(Fit4jTestExecutionRegistry.INSTANCE.currentState());
    }

    @Test
    void startsWithoutAnAvailableDockerEndpoint() {
        assertEquals("tcp://127.0.0.1:1", System.getenv("DOCKER_HOST"));
        assertThrows(IOException.class, () -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress("127.0.0.1", 1), 250);
            }
        });
    }

    private void assertBeanAbsent(String beanName) {
        assertFalse(
            applicationContext.containsBean(beanName),
            () -> "FIT4J infrastructure bean was registered for a plain Spring Boot test: " + beanName
        );
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }
}
