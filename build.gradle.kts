import com.google.protobuf.gradle.id
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.gradle.jvm.tasks.Jar
import org.cyclonedx.gradle.CyclonedxDirectTask
import groovy.json.JsonSlurper
import java.security.MessageDigest
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

data class PublishedDependency(val coordinate: String, val version: String, val scope: String)


plugins {
	`java-library`
	kotlin("jvm")
	kotlin("plugin.spring")
    id("com.google.protobuf") version "0.9.6"
    id("org.jetbrains.kotlinx.binary-compatibility-validator") version "0.18.2"
    id("org.cyclonedx.bom") version "3.6.1"
    id("signing")
    id("com.vanniktech.maven.publish") version "0.34.0"
}

apiValidation {
	apiDumpDirectory = "verification/api"
	// Public for Spring discovery, but explicitly outside the supported consumer API.
	ignoredPackages.add("org.fit4j.autoconfigure")
	ignoredPackages.add("org.fit4j.context")
	ignoredPackages.add("org.fit4j.expression")
	ignoredPackages.add("org.fit4j.scope")
	ignoredClasses.addAll(
		listOf(
			"org.fit4j.grpc.DefaultGrpcMockResponseProvider",
			"org.fit4j.grpc.GrpcClassScanner",
			"org.fit4j.grpc.GrpcResponseBuilderRegistry",
			"org.fit4j.grpc.GrpcTestFixtureBuilder",
			"org.fit4j.grpc.GrpcTypeDescriptorsProvider",
			"org.fit4j.grpc.JsonToGrpcResponseConverter",
			"org.fit4j.grpc.TestGrpcServiceConfigurer",
			"org.fit4j.grpc.TestGrpcServiceDefinition",
			"org.fit4j.grpc.TestGrpcServiceDefinitionProvider",
			"org.fit4j.helper.BrowserLauncher",
			"org.fit4j.helper.ClassScanner",
			"org.fit4j.helper.GrpcClasspath",
			"org.fit4j.http.DefaultHttpMockResponseProvider",
			"org.fit4j.http.HttpHeadersRegisteringRequestInterceptor",
			"org.fit4j.http.HttpServerDispatcher",
			"org.fit4j.http.HttpServerWrapper",
			"org.fit4j.http.HttpTestFixtureBuilder",
			"org.fit4j.http.JsonToHttpResponseConverter",
			"org.fit4j.http.MockWebServerProperties",
			"org.fit4j.kafka.Fit4jExecutionIdKafkaRecordInterceptor",
			"org.fit4j.kafka.Fit4jExecutionIdProducerInterceptor",
			"org.fit4j.kafka.Fit4jKafkaExecutionIdProducerFactoryCustomizer",
			"org.fit4j.kafka.KafkaListenerContainerFactoryTrackingBeanPostProcessor",
			"org.fit4j.kafka.KafkaMessageTrackingProducerListener",
			"org.fit4j.kafka.KafkaMessageTrackingRecordInterceptor",
			"org.fit4j.kafka.KafkaRecordInterceptorChainSupport",
			"org.fit4j.kafka.KafkaTemplateTrackingBeanPostProcessor",
			"org.fit4j.kafka.KafkaTestEnabledCondition",
			"org.fit4j.kafka.TestKafkaConsumerDefinitionProvider",
			"org.fit4j.kafka.TestMessageListener",
			"org.fit4j.kafka.TopicNameExpressionResolver",
			"org.fit4j.testcontainers.ContainerMapExpressionResolver",
			"org.fit4j.testcontainers.NetworkFaultPropertySourceFactory",
			"org.fit4j.testcontainers.NetworkFaultRegistrar",
			"org.fit4j.testcontainers.NetworkFaultUpstreamPortResolver",
			"org.fit4j.testcontainers.ProxiedTargetParser",
			"org.fit4j.testcontainers.TestContainerDefinitionRegistrar",
			"org.fit4j.testcontainers.TestContainerResourcePaths",
			"org.fit4j.testcontainers.TestContainersDefinitionProvider",
			"org.fit4j.testcontainers.ToxiproxyBootstrap",
		)
	)
}

tasks.named("check") {
	dependsOn("apiCheck")
}

tasks.withType<Jar>().configureEach {
	from(rootProject.file("LICENSE")) {
		into("META-INF")
	}
	from(rootProject.file("NOTICE")) {
		into("META-INF")
	}
	from(rootProject.file("LICENSE-THIRD-PARTY.md")) {
		into("META-INF")
	}
}

val runtimeSbom = tasks.named<CyclonedxDirectTask>("cyclonedxDirectBom") {
	description = "Generates a CycloneDX SBOM for the resolved FIT4J runtime graph."
	includeConfigs = listOf("runtimeClasspath")
	testConfigs = emptyList()
	includeLicenseText = false
	failOnUnresolvedDependencies = true
	xmlOutput.unsetConvention()
	jsonOutput.set(layout.buildDirectory.file("reports/sbom/bom.json"))
}

val javaToolchainVersion: String by project
val javaBytecodeVersion: String by project
val protobufJavaVersion: String by project
val springGrpcVersion: String by project // unused; gRPC starters ship with Boot 4.1
val grpcVersion: String by project
val grpcKotlinStubVersion: String by project
val testJavaVersion: Provider<Int> = providers.gradleProperty("testJavaVersion")
	.orElse(javaToolchainVersion)
	.map(String::toInt)

repositories {
	mavenCentral()
}

configurations.all {
	resolutionStrategy.eachDependency {
		if (requested.group == "io.grpc" && requested.name !in setOf("grpc-kotlin-stub", "protoc-gen-grpc-java", "protoc-gen-grpc-kotlin")) {
			useVersion(grpcVersion)
			because("Align gRPC Java artifacts; spring-grpc-core 1.1 can pull a newer grpc-core than grpc-netty from the Boot BOM")
		}
	}
}

dependencies {
	val springBootVersion : String by project
	val springKafkaVersion : String by project
	val slf4jVersion: String by project
	val kotlinVersion : String by project
	val mockkVersion : String by project
	val protobufJavaVersion : String by project
	val dynamoDBLocalVersion : String by project
	val redisVersion: String by project
	val h2Version: String by project
	val byteBuddyVersion: String by project
	val snakeYamlVersion: String by project
	val commonsLangVersion: String by project
	val jacksonVersion: String by project
	val testcontainersVersion: String by project
	val elasticsearchVersion: String by project
	val embeddedRedisVersion: String by project
	val embeddedPostgresVersion: String by project
	val jakartaAnnotationVersion: String by project
	val cucumberVersion: String by project
	val lz4Version: String by project
	val log4jVersion: String by project
	val snappyVersion: String by project

	compileOnly(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
	testImplementation(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
	implementation("org.springframework.boot:spring-boot-starter-jdbc:$springBootVersion")
	compileOnly("org.springframework.boot:spring-boot-starter-webmvc")
	compileOnly("org.springframework.boot:spring-boot-starter-grpc-server")
	compileOnly("org.springframework.boot:spring-boot-starter-grpc-client")
	compileOnly("io.grpc:grpc-inprocess")
	compileOnly("io.grpc:grpc-api")
	compileOnly("io.grpc:grpc-stub")
	compileOnly("io.github.openfeign:feign-core:13.6")
	testImplementation("io.github.openfeign:feign-core:13.6")
	testImplementation("org.springframework.cloud:spring-cloud-starter-openfeign:5.0.4")
	testImplementation("io.grpc:grpc-kotlin-stub")
	api("org.springframework.boot:spring-boot-test:$springBootVersion")
	api("org.springframework.boot:spring-boot-restclient:$springBootVersion")
	implementation("org.springframework.boot:spring-boot-resttestclient:$springBootVersion")
	implementation("org.springframework.boot:spring-boot-starter:$springBootVersion")
	implementation("org.slf4j:slf4j-api:$slf4jVersion")
	implementation("org.springframework.boot:spring-boot-kafka:$springBootVersion")
	implementation("org.springframework.boot:spring-boot-jackson:$springBootVersion")
	implementation("com.h2database:h2:$h2Version")
	implementation("org.springframework.kafka:spring-kafka-test:$springKafkaVersion")
	api("org.springframework.kafka:spring-kafka:$springKafkaVersion")
	implementation("net.bytebuddy:byte-buddy:$byteBuddyVersion")
	implementation("org.yaml:snakeyaml:$snakeYamlVersion")
	implementation("org.apache.commons:commons-lang3:$commonsLangVersion")
	api("tools.jackson.module:jackson-module-kotlin:$jacksonVersion")
	api("org.jetbrains.kotlin:kotlin-stdlib:$kotlinVersion")
	implementation("org.jetbrains.kotlin:kotlin-reflect:$kotlinVersion")
	api("com.google.protobuf:protobuf-java:$protobufJavaVersion")
	api("com.google.protobuf:protobuf-java-util:$protobufJavaVersion")
	testImplementation("io.mockk:mockk:$mockkVersion")
	testImplementation("org.springframework.boot:spring-boot-starter-grpc-server")
	testImplementation("org.springframework.boot:spring-boot-starter-grpc-client")
	testImplementation("org.springframework.boot:spring-boot-starter-grpc-server-test")
	testImplementation("org.springframework.boot:spring-boot-starter-grpc-client-test")
	api("org.testcontainers:testcontainers:$testcontainersVersion")
	api("org.testcontainers:testcontainers-junit-jupiter:$testcontainersVersion")
	implementation("org.testcontainers:testcontainers-kafka:$testcontainersVersion")
	api("org.testcontainers:testcontainers-elasticsearch:$testcontainersVersion")
	implementation("org.testcontainers:testcontainers-mysql:$testcontainersVersion")
	implementation("org.testcontainers:testcontainers-postgresql:$testcontainersVersion")
	api("org.testcontainers:testcontainers-toxiproxy:$testcontainersVersion")
	api("co.elastic.clients:elasticsearch-java:$elasticsearchVersion")
	api("redis.clients:jedis:$redisVersion")
	implementation("com.github.codemonstur:embedded-redis:$embeddedRedisVersion")

	// Security floors for transitive libraries pinned by Kafka and Elasticsearch.
	// Keep these direct so both Gradle module metadata and the Maven POM protect consumers.
	implementation("at.yawk.lz4:lz4-java:$lz4Version")
	implementation("org.apache.logging.log4j:log4j-api:$log4jVersion")
	implementation("org.apache.logging.log4j:log4j-core:$log4jVersion")
	implementation("org.xerial.snappy:snappy-java:$snappyVersion")

	// DynamoDB Local has a non-standard, non-redistributable license. Compile against it without
	// publishing it; consumers explicitly add and accept the dependency when using @EmbeddedDynamoDB.
	compileOnly("com.amazonaws:DynamoDBLocal:$dynamoDBLocalVersion") {
		exclude(group = "org.slf4j", module = "slf4j-api")
		exclude(group = "org.apache.logging.log4j", module = "log4j-api")
		exclude(group = "org.apache.logging.log4j", module = "log4j-core")
	}
	testImplementation("com.amazonaws:DynamoDBLocal:$dynamoDBLocalVersion") {
		exclude(group = "org.slf4j", module = "slf4j-api")
		exclude(group = "org.apache.logging.log4j", module = "log4j-api")
		exclude(group = "org.apache.logging.log4j", module = "log4j-core")
	}

	implementation("jakarta.annotation:jakarta.annotation-api:$jakartaAnnotationVersion")

    api("io.zonky.test:embedded-postgres:$embeddedPostgresVersion")

	testImplementation("org.springframework.boot:spring-boot-starter-test-classic")
	testImplementation("org.springframework.boot:spring-boot-resttestclient")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc")
	testImplementation("com.mysql:mysql-connector-j")
    testImplementation("org.postgresql:postgresql")
	testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-core")
	testImplementation("io.cucumber:cucumber-java:$cucumberVersion")
	testImplementation("io.cucumber:cucumber-spring:$cucumberVersion")
	testImplementation("io.cucumber:cucumber-junit-platform-engine:$cucumberVersion")
	testImplementation("org.junit.platform:junit-platform-suite")
}

tasks.withType<KotlinCompile>().configureEach {
	compilerOptions {
		freeCompilerArgs.add("-Xjsr305=strict")
		jvmTarget.set(JvmTarget.fromTarget(javaBytecodeVersion))
	}
}

tasks.withType<Test> {
	useJUnitPlatform()
	javaLauncher.set(javaToolchains.launcherFor {
		languageVersion.set(testJavaVersion.map(JavaLanguageVersion::of))
	})
	minHeapSize = "1g"
	maxHeapSize = "5g"
	maxParallelForks = 8
	jvmArgs("--enable-native-access=ALL-UNNAMED")
	// DynamoDBLocal embeds an older shaded kotlin.reflect; prefer Boot/Kotlin BOM jars first.
	val unresolvedClasspath = classpath
	classpath = objects.fileCollection().from(
		unresolvedClasspath.elements.map { elements ->
			elements.map { it.asFile }.sortedWith(
				compareBy(
					{ file ->
						when {
							file.name.startsWith("kotlin-stdlib") -> 0
							file.name.startsWith("kotlin-reflect") -> 1
							file.name.contains("DynamoDBLocal") -> 3
							else -> 2
						}
					},
					{ it.name },
				)
			)
		}
	)
}

tasks.withType<PublishToMavenRepository> {
	mustRunAfter(tasks.named("test"))
}

java {
	toolchain {
		languageVersion.set(JavaLanguageVersion.of(javaToolchainVersion.toInt()))
	}
	sourceCompatibility = JavaVersion.toVersion(javaBytecodeVersion)
	targetCompatibility = JavaVersion.toVersion(javaBytecodeVersion)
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
        ofSourceSet("test").forEach {
            it.plugins {
                id("grpc")
                id("grpckt")
            }
        }
    }
}

val candidatePublicationBuild = gradle.startParameter.taskNames.any {
    it.substringAfterLast(':') in setOf(
        "releaseCheck", "verifyExamples", "verifyGradleConsumers", "verifyMavenConsumer", "verifyExternalConsumers",
    ) ||
        it.contains("CandidateRepository", ignoreCase = true)
}

mavenPublishing {
    publishToMavenCentral(true)
    if (!candidatePublicationBuild) {
        signAllPublications()
    }
}

mavenPublishing {
    coordinates("${project.group}", "${project.name}", "${project.version}")

    pom {
        name.set("FIT4J")
        description.set("Functional Integration Testing Library for Java and Kotlin microservices")
        inceptionYear.set("2025")
        url.set("https://github.com/harezmi/fit4j")
        licenses {
            license {
                name.set("The Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("repo")
            }
        }
        developers {
            developer {
                id.set("harezmi")
                name.set("Kenan Sevindik")
                email.set("ksevindik@gmail.com")
            }
        }
        scm {
            connection.set("scm:git:https://github.com/harezmi/fit4j.git")
            developerConnection.set("scm:git:ssh://git@github.com/harezmi/fit4j.git")
            url.set("https://github.com/harezmi/fit4j")
        }
    }
}

signing {
    useGpgCmd()
    if (!candidatePublicationBuild) {
        sign(publishing.publications)
    }
}

val candidateRepository = layout.buildDirectory.dir("candidate-repository")

publishing {
    repositories {
        maven {
            name = "candidate"
            url = uri(candidateRepository)
        }
    }
}

val signingTasks: TaskCollection<Sign> = tasks.withType<Sign>()
tasks.withType<PublishToMavenRepository>().configureEach {
    mustRunAfter(signingTasks)
}

val verifyReleaseSignatures by tasks.registering(Exec::class) {
	group = LifecycleBasePlugin.VERIFICATION_GROUP
	description = "Creates and cryptographically verifies every detached Maven publication signature."
	dependsOn("signMavenPublication")
	commandLine(
		"bash",
		"verification/supply-chain/verify-signatures.sh",
		project.version.toString(),
	)
}

val verifyReleaseChecksums by tasks.registering {
	group = LifecycleBasePlugin.VERIFICATION_GROUP
	description = "Generates and verifies SHA-256 and SHA-512 checksums for publication artifacts and signatures."
	dependsOn("signMavenPublication")

	doLast {
		val version = project.version.toString()
		val artifacts = listOf(
			file("build/libs/fit4j-$version.jar"),
			file("build/libs/fit4j-$version-sources.jar"),
			file("build/libs/fit4j-$version-javadoc.jar"),
			file("build/publications/maven/pom-default.xml"),
			file("build/publications/maven/module.json"),
		).flatMap { listOf(it, file("${it.path}.asc")) }

		fun digest(file: File, algorithm: String): String {
			val digest = MessageDigest.getInstance(algorithm)
			file.inputStream().buffered().use { input ->
				val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
				while (true) {
					val count = input.read(buffer)
					if (count < 0) break
					digest.update(buffer, 0, count)
				}
			}
			return digest.digest().joinToString("") { "%02x".format(it) }
		}

		artifacts.forEach { artifact ->
			check(artifact.isFile && artifact.length() > 0) { "Missing release input: $artifact" }
			mapOf("sha256" to "SHA-256", "sha512" to "SHA-512").forEach { (extension, algorithm) ->
				val expected = digest(artifact, algorithm)
				val checksum = file("${artifact.path}.$extension")
				checksum.writeText("$expected  ${artifact.name}\n")
				val recorded = checksum.readText().substringBefore(' ')
				check(recorded == digest(artifact, algorithm)) { "Invalid $algorithm checksum for ${artifact.name}" }
			}
		}
		println("Generated and verified SHA-256/SHA-512 checksums for ${artifacts.size} release files.")
	}
}

tasks.register("verifyReleaseArtifacts") {
	group = LifecycleBasePlugin.VERIFICATION_GROUP
	description = "Verifies release signatures and checksums that require the maintainer signing key."
	dependsOn(verifyReleaseSignatures, verifyReleaseChecksums)
}

tasks.register<Exec>("verifyExamples") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Publishes the candidate to an isolated repository and tests the examples against it."
    dependsOn("publishMavenPublicationToCandidateRepository")
    workingDir("examples")
    commandLine(
        "./gradlew",
        "test",
        "--no-daemon",
        "--max-workers=2",
        "-Pfit4jRepository=${candidateRepository.get().asFile.toURI()}",
        "-Pfit4jVersion=${project.version}",
    )
}

val verifyGradleConsumers by tasks.registering(Exec::class) {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Tests Java and Kotlin Gradle consumers against the isolated candidate publication."
    dependsOn("publishMavenPublicationToCandidateRepository")
    commandLine(
        "./gradlew",
        "-p",
        "verification/consumers/gradle",
        "test",
        "--no-daemon",
        "-Pfit4jRepository=${candidateRepository.get().asFile.toURI()}",
        "-Pfit4jVersion=${project.version}",
    )
}

val verifyMavenConsumer by tasks.registering(Exec::class) {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Tests a Java 17 Maven consumer against the candidate POM."
    dependsOn("publishMavenPublicationToCandidateRepository")
    commandLine(
        "mvn",
        "--batch-mode",
        "--update-snapshots",
        "--file",
        "verification/consumers/maven/pom.xml",
        "-Dfit4j.repository=${candidateRepository.get().asFile.toURI()}",
        "-Dfit4j.version=${project.version}",
        "test",
    )
}

tasks.register("verifyExternalConsumers") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Tests Gradle module metadata and Maven POM consumption of the candidate publication."
    dependsOn(verifyGradleConsumers, verifyMavenConsumer)
}

val verifyArtifactContents by tasks.registering {
	group = LifecycleBasePlugin.VERIFICATION_GROUP
	description = "Verifies that publication JARs contain only intended release content."
	dependsOn("jar", "sourcesJar", "plainJavadocJar")

	val mainJar = tasks.named<Jar>("jar").flatMap { it.archiveFile }
	val sourcesJar = tasks.named<Jar>("sourcesJar").flatMap { it.archiveFile }
	val javadocJar = tasks.named<Jar>("plainJavadocJar").flatMap { it.archiveFile }
	inputs.files(mainJar, sourcesJar, javadocJar)

	doLast {
		fun entries(archive: File): Set<String> = ZipFile(archive).use { zip ->
			zip.entries().asSequence().map { it.name }.toSet()
		}

		fun requireEntries(archive: File, actual: Set<String>, required: Set<String>) {
			val missing = required - actual
			check(missing.isEmpty()) {
				"${archive.name} is missing required entries: ${missing.sorted().joinToString()}"
			}
		}

		val legalEntries = setOf("META-INF/LICENSE", "META-INF/NOTICE", "META-INF/LICENSE-THIRD-PARTY.md")
		val mainArchive = mainJar.get().asFile
		val mainEntries = entries(mainArchive)
		requireEntries(
			mainArchive,
			mainEntries,
			legalEntries + setOf(
				"org/fit4j/annotation/FIT.class",
				"org/fit4j/async/EnableFit4jAsync.class",
				"org/fit4j/async/AsyncTestSupport.class",
				"org/fit4j/autoconfigure/TestAsyncAutoConfiguration.class",
				"org/fit4j/context/AsyncContextCustomizerFactory.class",
				"META-INF/spring.factories",
				"META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports",
				"META-INF/spring/org.springframework.boot.env.EnvironmentPostProcessor.imports",
			),
		)

		val forbiddenMainEntries = mainEntries.filter { entry ->
			entry == "application.properties" ||
				entry.startsWith("com/example/fit4j/grpc/") ||
				entry.startsWith("org/fit4j/examples/") ||
				entry.endsWith(".kt") || entry.endsWith(".java") ||
				entry.endsWith(".proto") || entry.endsWith(".log") || entry.endsWith(".api")
		}
		check(forbiddenMainEntries.isEmpty()) {
			"${mainArchive.name} contains development-only entries: ${forbiddenMainEntries.sorted().joinToString()}"
		}

		ZipFile(mainArchive).use { zip ->
			val wrongBytecode = zip.entries().asSequence()
				.filter { !it.isDirectory && it.name.endsWith(".class") }
				.mapNotNull { entry ->
					zip.getInputStream(entry).use { input ->
						val header = ByteArray(8)
						check(input.read(header) == header.size) { "Cannot read class header for ${entry.name}" }
						val magic = header.take(4).joinToString("") { "%02x".format(it) }
						check(magic == "cafebabe") { "Invalid class header for ${entry.name}" }
						val major = ((header[6].toInt() and 0xff) shl 8) or (header[7].toInt() and 0xff)
						if (major == 61) null else "${entry.name} (major=$major)"
					}
				}.toList()
			check(wrongBytecode.isEmpty()) {
				"${mainArchive.name} contains classes that do not target Java 17: ${wrongBytecode.joinToString()}"
			}

			val forbiddenText = listOf(projectDir.absolutePath, "/Users/", "C:\\Users\\")
			val leakedPaths = zip.entries().asSequence()
				.filter { entry ->
					!entry.isDirectory && !entry.name.endsWith(".class") && entry.size in 0..1_000_000
				}
				.mapNotNull { entry ->
					val text = zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
					forbiddenText.firstOrNull(text::contains)?.let { "${entry.name} contains '$it'" }
				}.toList()
			check(leakedPaths.isEmpty()) {
				"${mainArchive.name} contains machine-specific paths: ${leakedPaths.joinToString()}"
			}
		}

		val sourcesArchive = sourcesJar.get().asFile
		val sourceEntries = entries(sourcesArchive)
		requireEntries(
			sourcesArchive,
			sourceEntries,
			legalEntries + "org/fit4j/annotation/FIT.kt",
		)
		val forbiddenSourceEntries = sourceEntries.filter { entry ->
			entry.startsWith("src/test/") || entry.startsWith("com/example/fit4j/grpc/") ||
				entry.startsWith("org/fit4j/examples/") || entry.endsWith(".class") || entry.endsWith(".log")
		}
		check(forbiddenSourceEntries.isEmpty()) {
			"${sourcesArchive.name} contains test or generated content: ${forbiddenSourceEntries.sorted().joinToString()}"
		}

		val javadocArchive = javadocJar.get().asFile
		val javadocEntries = entries(javadocArchive)
		requireEntries(javadocArchive, javadocEntries, legalEntries + "META-INF/MANIFEST.MF")
		check(javadocEntries.none { it.endsWith(".class") || it.endsWith(".kt") || it.endsWith(".java") }) {
			"${javadocArchive.name} contains unexpected class or source files"
		}
	}
}

val verifyPublicationMetadata by tasks.registering {
	group = LifecycleBasePlugin.VERIFICATION_GROUP
	description = "Verifies Maven POM and Gradle module metadata for the published component."
	dependsOn("generatePomFileForMavenPublication", "generateMetadataFileForMavenPublication")

	val pomFile = layout.buildDirectory.file("publications/maven/pom-default.xml")
	val moduleFile = layout.buildDirectory.file("publications/maven/module.json")
	inputs.files(pomFile, moduleFile)

	doLast {
		val expectedApiDependencies = setOf(
			"org.springframework.boot:spring-boot-test",
			"org.springframework.boot:spring-boot-restclient",
			"org.springframework.kafka:spring-kafka",
			"tools.jackson.module:jackson-module-kotlin",
			"org.jetbrains.kotlin:kotlin-stdlib",
			"com.google.protobuf:protobuf-java",
			"com.google.protobuf:protobuf-java-util",
			"org.testcontainers:testcontainers",
			"org.testcontainers:testcontainers-junit-jupiter",
			"org.testcontainers:testcontainers-elasticsearch",
			"org.testcontainers:testcontainers-toxiproxy",
			"co.elastic.clients:elasticsearch-java",
			"redis.clients:jedis",
			"io.zonky.test:embedded-postgres",
		)
		val expectedRuntimeDependencies = setOf(
			"org.springframework.boot:spring-boot-starter-jdbc",
			"org.springframework.boot:spring-boot-resttestclient",
			"org.springframework.boot:spring-boot-starter",
			"org.slf4j:slf4j-api",
			"org.springframework.boot:spring-boot-kafka",
			"org.springframework.boot:spring-boot-jackson",
			"com.h2database:h2",
			"org.springframework.kafka:spring-kafka-test",
			"net.bytebuddy:byte-buddy",
			"org.yaml:snakeyaml",
			"org.apache.commons:commons-lang3",
			"org.jetbrains.kotlin:kotlin-reflect",
			"org.testcontainers:testcontainers-kafka",
			"org.testcontainers:testcontainers-mysql",
			"org.testcontainers:testcontainers-postgresql",
			"com.github.codemonstur:embedded-redis",
			"at.yawk.lz4:lz4-java",
			"org.apache.logging.log4j:log4j-api",
			"org.apache.logging.log4j:log4j-core",
			"org.xerial.snappy:snappy-java",
			"jakarta.annotation:jakarta.annotation-api",
		)

		fun requireFixedReleaseDependencyVersions(dependencies: Collection<PublishedDependency>, source: String) {
			val invalid = dependencies.filter { dependency ->
				dependency.version.isBlank() || dependency.version.endsWith("-SNAPSHOT") ||
					dependency.version.contains('+') || dependency.version.any { it == '[' || it == ']' || it == '(' || it == ')' }
			}
			check(invalid.isEmpty()) {
				"$source contains missing, snapshot, dynamic, or ranged dependency versions: ${invalid.joinToString()}"
			}
		}

		val pom = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(pomFile.get().asFile)
		fun firstText(tagName: String): String = pom.getElementsByTagName(tagName).item(0)?.textContent?.trim().orEmpty()
		check(firstText("groupId") == project.group.toString()) { "Unexpected POM groupId: ${firstText("groupId")}" }
		check(firstText("artifactId") == project.name) { "Unexpected POM artifactId: ${firstText("artifactId")}" }
		check(firstText("version") == project.version.toString()) { "Unexpected POM version: ${firstText("version")}" }
		check(firstText("name") == "FIT4J") { "Unexpected POM project name: ${firstText("name")}" }
		check(firstText("url") == "https://github.com/harezmi/fit4j") { "Unexpected POM project URL: ${firstText("url")}" }
		check(firstText("license").isNotBlank()) { "POM license metadata is missing" }
		check(firstText("developer").isNotBlank()) { "POM developer metadata is missing" }
		check(firstText("scm").isNotBlank()) { "POM SCM metadata is missing" }

		val pomDependencies = pom.getElementsByTagName("dependency").let { nodes ->
			(0 until nodes.length).map { index ->
				val element = nodes.item(index) as org.w3c.dom.Element
				fun childText(name: String): String = element.getElementsByTagName(name).item(0)?.textContent?.trim().orEmpty()
				PublishedDependency(
					coordinate = "${childText("groupId")}:${childText("artifactId")}",
					version = childText("version"),
					scope = childText("scope"),
				)
			}
		}
		requireFixedReleaseDependencyVersions(pomDependencies, "POM")
		val pomApi = pomDependencies.filter { it.scope == "compile" }.map { it.coordinate }.toSet()
		val pomRuntime = pomDependencies.filter { it.scope == "runtime" }.map { it.coordinate }.toSet()
		check(pomApi == expectedApiDependencies) {
			"POM compile dependencies differ from the published API contract. Missing=${expectedApiDependencies - pomApi}, unexpected=${pomApi - expectedApiDependencies}"
		}
		check(pomRuntime == expectedRuntimeDependencies) {
			"POM runtime dependencies differ from the published runtime contract. Missing=${expectedRuntimeDependencies - pomRuntime}, unexpected=${pomRuntime - expectedRuntimeDependencies}"
		}

		@Suppress("UNCHECKED_CAST")
		val module = JsonSlurper().parse(moduleFile.get().asFile) as Map<String, Any?>
		val component = module["component"] as Map<*, *>
		check(component["group"] == project.group.toString()) { "Unexpected module group: ${component["group"]}" }
		check(component["module"] == project.name) { "Unexpected module name: ${component["module"]}" }
		check(component["version"] == project.version.toString()) { "Unexpected module version: ${component["version"]}" }
		val variants = (module["variants"] as List<*>).map { it as Map<*, *> }
		fun variant(name: String): Map<*, *> = variants.singleOrNull { it["name"] == name }
			?: error("Gradle module metadata is missing variant '$name'")
		fun variantDependencies(name: String): List<PublishedDependency> {
			val dependencies = variant(name)["dependencies"] as? List<*> ?: emptyList<Any>()
			return dependencies.map { raw ->
				val dependency = raw as Map<*, *>
				val version = dependency["version"] as Map<*, *>
				PublishedDependency(
					coordinate = "${dependency["group"]}:${dependency["module"]}",
					version = version["requires"].toString(),
					scope = name,
				)
			}
		}
		fun requireJava17(name: String) {
			val attributes = variant(name)["attributes"] as Map<*, *>
			check(attributes["org.gradle.jvm.version"] == 17) {
				"Variant '$name' does not target Java 17: ${attributes["org.gradle.jvm.version"]}"
			}
		}

		val moduleApi = variantDependencies("apiElements")
		val moduleRuntime = variantDependencies("runtimeElements")
		requireFixedReleaseDependencyVersions(moduleApi + moduleRuntime, "Gradle module metadata")
		check(moduleApi.map { it.coordinate }.toSet() == expectedApiDependencies) {
			"Gradle apiElements dependencies differ from the published API contract"
		}
		check(moduleRuntime.map { it.coordinate }.toSet() == expectedApiDependencies + expectedRuntimeDependencies) {
			"Gradle runtimeElements dependencies differ from the published runtime contract"
		}
		requireJava17("apiElements")
		requireJava17("runtimeElements")
		variant("sourcesElements")
	}
}

val verifyRuntimeSbom by tasks.registering {
	group = LifecycleBasePlugin.VERIFICATION_GROUP
	description = "Verifies the CycloneDX inventory for the resolved FIT4J runtime graph."
	dependsOn(runtimeSbom)

	val sbomFile = layout.buildDirectory.file("reports/sbom/bom.json")
	inputs.file(sbomFile)

	doLast {
		@Suppress("UNCHECKED_CAST")
		val sbom = JsonSlurper().parse(sbomFile.get().asFile) as Map<String, Any?>
		check(sbom["bomFormat"] == "CycloneDX") { "Runtime inventory is not a CycloneDX SBOM" }
		check(sbom["specVersion"] == "1.6") { "Unexpected CycloneDX version: ${sbom["specVersion"]}" }

		val metadata = sbom["metadata"] as Map<*, *>
		val component = metadata["component"] as Map<*, *>
		check(component["group"] == project.group.toString()) { "Unexpected SBOM component group" }
		check(component["name"] == project.name) { "Unexpected SBOM component name" }
		check(component["version"] == project.version.toString()) { "Unexpected SBOM component version" }

		val components = (sbom["components"] as? List<*>)?.map { it as Map<*, *> }.orEmpty()
		check(components.isNotEmpty()) { "Runtime SBOM has no dependency components" }
		val mockingLibraries = components.filter { it["group"] in setOf("io.mockk", "org.mockito") }
		check(mockingLibraries.isEmpty()) {
			"Mocking frameworks must remain test-only: " + mockingLibraries.joinToString { it["purl"].toString() }
		}
		val incomplete = components.filter { dependency ->
			dependency["group"].toString().isBlank() || dependency["name"].toString().isBlank() ||
				dependency["version"].toString().isBlank() || dependency["purl"].toString().isBlank() ||
				(dependency["licenses"] as? List<*>)?.isEmpty() != false
		}
		check(incomplete.isEmpty()) {
			"Runtime SBOM components lack coordinates, purls, or license metadata: " +
				incomplete.joinToString { "${it["group"]}:${it["name"]}:${it["version"]}" }
		}
		val nonReleaseVersions = components.filter { dependency ->
			val version = dependency["version"].toString()
			version.endsWith("-SNAPSHOT") || version.contains('+') ||
				version.any { it == '[' || it == ']' || it == '(' || it == ')' }
		}
		check(nonReleaseVersions.isEmpty()) {
			"Runtime SBOM contains snapshot, dynamic, or ranged dependency versions: " +
				nonReleaseVersions.joinToString { "${it["group"]}:${it["name"]}:${it["version"]}" }
		}
		check(components.map { it["purl"] }.toSet().size == components.size) {
			"Runtime SBOM contains duplicate package URLs"
		}

		val dependencyNodes = sbom["dependencies"] as? List<*> ?: emptyList<Any>()
		check(dependencyNodes.size == components.size + 1) {
			"Runtime SBOM dependency graph is incomplete: ${dependencyNodes.size} nodes for ${components.size} dependencies"
		}
	}
}

tasks.named("check") {
	dependsOn(verifyArtifactContents, verifyPublicationMetadata, verifyRuntimeSbom)
}

tasks.register("releaseCheck") {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    description = "Checks the library and tests external consumers and examples against the local release candidate."
    dependsOn("check", "verifyExternalConsumers", "verifyExamples")
}

apply(from = "gradle/sync-docs-version.gradle.kts")
