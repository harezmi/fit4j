val springBootVersion: String by project

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:$springBootVersion"))
    implementation("org.springframework:spring-context")
    testImplementation("org.springframework.boot:spring-boot-starter-jdbc")
}
