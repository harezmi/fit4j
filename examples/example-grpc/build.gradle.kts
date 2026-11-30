import com.google.protobuf.gradle.id

plugins {
    id("com.google.protobuf")
}

val protobufJavaVersion: String by project
val grpcVersion: String by project
val grpcKotlinStubVersion: String by project

configurations.all {
    resolutionStrategy.eachDependency {
        if (requested.group == "io.grpc" && requested.name !in setOf("grpc-kotlin-stub", "protoc-gen-grpc-java", "protoc-gen-grpc-kotlin")) {
            useVersion(grpcVersion)
            because("Align gRPC Java artifacts with FIT4J")
        }
    }
}

dependencies {
    testImplementation("org.springframework.boot:spring-boot-starter-grpc-server")
    testImplementation("org.springframework.boot:spring-boot-starter-grpc-client")
    testImplementation("io.grpc:grpc-inprocess")
    testImplementation("io.grpc:grpc-kotlin-stub:$grpcKotlinStubVersion")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core")
    testImplementation("com.google.protobuf:protobuf-java:$protobufJavaVersion")
    testImplementation("com.google.protobuf:protobuf-java-util:$protobufJavaVersion")
}

protobuf {
    protoc {
        artifact = "com.google.protobuf:protoc:$protobufJavaVersion"
    }
    plugins {
        id("grpc") {
            artifact = "io.grpc:protoc-gen-grpc-java:$grpcVersion"
        }
        id("grpckt") {
            artifact = "io.grpc:protoc-gen-grpc-kotlin:$grpcKotlinStubVersion:jdk8@jar"
        }
    }
    generateProtoTasks {
        all().configureEach {
            builtins {
                java { }
                kotlin { }
            }
            plugins {
                id("grpc")
                id("grpckt")
            }
        }
    }
}
