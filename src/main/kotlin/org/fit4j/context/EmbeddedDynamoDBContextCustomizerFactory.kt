package org.fit4j.context

import org.fit4j.dynamodb.EmbeddedDynamoDB
import org.springframework.test.context.ContextConfigurationAttributes
import org.springframework.test.context.ContextCustomizer

class EmbeddedDynamoDBContextCustomizerFactory : AbstractContextCustomizerFactory() {
    override fun buildContextCustomizer(
        testClass: Class<*>,
        configAttributes: MutableList<ContextConfigurationAttributes>
    ): ContextCustomizer? {
        return if (
            isClassPresent("com.amazonaws.services.dynamodbv2.local.embedded.DynamoDBEmbedded")
            && isAnnotationPresent(testClass,EmbeddedDynamoDB::class.java)) EmbeddedDynamoDBContextCustomizer()
        else null
    }
}
