// A normal Spring Boot test must not need Docker merely because FIT4J is on its classpath.
tasks.test {
    environment("DOCKER_HOST", "tcp://127.0.0.1:1")
}
