// Shared Java 17 consumer configuration is defined in the fixture root build.

val assertNoGrpcDependencies by tasks.registering {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Verifies that the published FIT4J dependency does not make gRPC mandatory."

    doLast {
        val grpcModules = configurations.getByName("testRuntimeClasspath")
            .incoming
            .resolutionResult
            .allComponents
            .mapNotNull { it.moduleVersion }
            .filter { it.group == "io.grpc" }
            .map { "${it.group}:${it.name}:${it.version}" }
            .sorted()

        check(grpcModules.isEmpty()) {
            "The non-gRPC consumer unexpectedly resolved: ${grpcModules.joinToString()}"
        }
    }
}

tasks.test {
    dependsOn(assertNoGrpcDependencies)
}
