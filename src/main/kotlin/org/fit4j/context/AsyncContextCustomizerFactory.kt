package org.fit4j.context

import org.fit4j.async.EnableFit4jAsync
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.test.context.ContextConfigurationAttributes
import org.springframework.test.context.ContextCustomizer

class AsyncContextCustomizerFactory : AbstractContextCustomizerFactory() {
    override fun buildContextCustomizer(
        testClass: Class<*>,
        configAttributes: MutableList<ContextConfigurationAttributes>
    ): ContextCustomizer? {
        val annotation = AnnotatedElementUtils.findMergedAnnotation(testClass, EnableFit4jAsync::class.java)
            ?: return null
        return AsyncContextCustomizer(annotation)
    }
}
