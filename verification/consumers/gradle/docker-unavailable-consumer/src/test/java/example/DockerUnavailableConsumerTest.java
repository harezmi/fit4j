package example;

import org.fit4j.annotation.FIT;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Import;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@FIT
@Import(DockerUnavailableConsumerTest.TestApplication.class)
class DockerUnavailableConsumerTest {
    @Test
    void startsFit4jWhenDockerIsUnavailableAndContainerFeaturesAreNotUsed() {
        assertEquals("tcp://127.0.0.1:1", System.getenv("DOCKER_HOST"));

        assertThrows(IOException.class, () -> {
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress("127.0.0.1", 1), 250);
            }
        });
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApplication {
    }
}
