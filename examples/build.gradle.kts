import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

val springBootVersion : String by project
val javaToolchainVersion: String by project
val javaBytecodeVersion: String by project
val fit4jVersion: String by project

plugins {
    `java-library`
    kotlin("jvm")
    kotlin("plugin.spring")
    id("com.google.protobuf") version "0.9.6" apply false
}

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
    implementation("org.springframework.boot:spring-boot-starter")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(javaToolchainVersion.toInt()))
    }
    sourceCompatibility = JavaVersion.toVersion(javaBytecodeVersion)
    targetCompatibility = JavaVersion.toVersion(javaBytecodeVersion)
}

tasks.withType<KotlinCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.add("-Xjsr305=strict")
        jvmTarget.set(JvmTarget.fromTarget(javaBytecodeVersion))
    }
}

tasks.jar {
    from(sourceSets.main.get().output)
}

subprojects {
    apply(plugin = "java-library")
    apply(plugin = "kotlin")
    apply(plugin = "kotlin-spring")

    dependencies {
        // Provides the shared ExamplesParentApplication bootstrap class; FIT4J itself still resolves
        // exclusively from the isolated candidate Maven repository.
        testImplementation(project(":"))

        testImplementation(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))

        testImplementation("org.springframework.boot:spring-boot-starter-test")
        testImplementation("io.github.harezmi:fit4j:$fit4jVersion")
    }

    java {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(javaToolchainVersion.toInt()))
        }
        sourceCompatibility = JavaVersion.toVersion(javaBytecodeVersion)
        targetCompatibility = JavaVersion.toVersion(javaBytecodeVersion)
    }

    tasks {
        withType<KotlinCompile>().configureEach {
            compilerOptions {
                freeCompilerArgs.add("-Xjsr305=strict")
                jvmTarget.set(JvmTarget.fromTarget(javaBytecodeVersion))
            }
        }

        test {
            useJUnitPlatform()
            minHeapSize = "2g"
            maxHeapSize = "15g"
            jvmArgs("--enable-native-access=ALL-UNNAMED")
        }
    }
}
