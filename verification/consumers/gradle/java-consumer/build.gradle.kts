// Shared Java 17 consumer configuration is defined in the fixture root build.

val assertOptionalDependenciesAbsent by tasks.registering {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Verifies that the published FIT4J dependency does not make opt-in integrations mandatory."

    doLast {
        val resolvedModules = configurations.getByName("testRuntimeClasspath")
            .incoming
            .resolutionResult
            .allComponents
            .mapNotNull { it.moduleVersion }

        val grpcModules = resolvedModules
            .filter { it.group == "io.grpc" }
            .map { "${it.group}:${it.name}:${it.version}" }
            .sorted()

        check(grpcModules.isEmpty()) {
            "The non-gRPC consumer unexpectedly resolved: ${grpcModules.joinToString()}"
        }

        val dynamoDbLocal = resolvedModules
            .filter { it.group == "com.amazonaws" && it.name == "DynamoDBLocal" }
            .map { "${it.group}:${it.name}:${it.version}" }

        check(dynamoDbLocal.isEmpty()) {
            "The consumer that did not opt in to embedded DynamoDB unexpectedly resolved: ${dynamoDbLocal.joinToString()}"
        }
    }
}

tasks.test {
    dependsOn(assertOptionalDependenciesAbsent)
}
