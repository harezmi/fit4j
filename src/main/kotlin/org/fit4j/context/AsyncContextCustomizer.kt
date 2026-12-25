package org.fit4j.context

import org.fit4j.async.EnableFit4jAsync
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.core.env.MapPropertySource
import org.springframework.test.context.ContextCustomizer
import org.springframework.test.context.MergedContextConfiguration

class AsyncContextCustomizer(private val async: EnableFit4jAsync) : ContextCustomizer {
    override fun customizeContext(context: ConfigurableApplicationContext, mergedConfig: MergedContextConfiguration) {
        val properties = mutableMapOf<String, Any>("fit4j.async.enabled" to true)
        if (async.executors.isNotEmpty()) {
            properties["fit4j.async.executors"] = async.executors.toList()
        }

        // Explicit annotation settings take precedence over inlined test properties.
        context.environment.propertySources.addFirst(MapPropertySource("fit4j-async-property-source", properties))
    }

    override fun equals(other: Any?): Boolean =
        other is AsyncContextCustomizer && async == other.async

    override fun hashCode(): Int = async.hashCode()
}
