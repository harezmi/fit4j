val protobufJavaVersion : String by project

dependencies{
    testImplementation("org.springframework.kafka:spring-kafka")
    testImplementation("org.springframework.kafka:spring-kafka-test")
    testImplementation("com.google.protobuf:protobuf-java:$protobufJavaVersion")
}
