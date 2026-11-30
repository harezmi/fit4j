plugins {
    kotlin("jvm") version "2.3.21" apply false
}

val fit4jVersion = providers.gradleProperty("fit4jVersion").get()

subprojects {
    apply(plugin = "java")

    dependencies {
        "testImplementation"("io.github.harezmi:fit4j:$fit4jVersion")
        "testImplementation"("org.springframework.boot:spring-boot-starter-test:4.1.0")
    }

    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion.set(JavaLanguageVersion.of(17))
        }
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }
}
