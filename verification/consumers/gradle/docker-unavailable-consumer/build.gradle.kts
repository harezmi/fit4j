// Use a deliberately unreachable endpoint so this fixture is independent of the host's Docker state.
tasks.test {
    environment("DOCKER_HOST", "tcp://127.0.0.1:1")
}
