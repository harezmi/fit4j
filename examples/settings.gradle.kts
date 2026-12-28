pluginManagement {
    val kotlinPluginVersion: String by settings
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        kotlin("jvm") version kotlinPluginVersion
        kotlin("plugin.spring") version kotlinPluginVersion
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
	repositories {
		maven {
			name = "fit4jCandidate"
			url = uri(providers.gradleProperty("fit4jRepository").orElse("../build/candidate-repository").get())
			content {
				includeModule("io.github.harezmi", "fit4j")
			}
		}
		mavenCentral()
	}
}

rootProject.name = "examples"

include("example-basic")
include("example-async")
include("example-kafka")
include("example-grpc")
include("example-elastic-search")
include("example-redis")
include("example-mysql")
include("example-kafka-testcontainers")
include("example-rest")
include("example-h2")
include("example-dynamodb-testcontainers")
include("example-dynamodb")
include("example-redis-embedded")
include("example-s3")
include("example-cucumber")
