package org.fit4j.async

/** Enables async probes in IT and FIT tests. Nonempty executor names override fit4j.async.executors. */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class EnableFit4jAsync(val executors: Array<String> = [])
