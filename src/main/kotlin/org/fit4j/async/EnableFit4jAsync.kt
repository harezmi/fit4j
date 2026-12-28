package org.fit4j.async

/**
 * Enables async probes in IT and FIT tests. Nonempty executor names override fit4j.async.executors.
 * With no names configured, fit4j discovers local singleton AsyncTaskExecutor beans with the
 * application role. Selected executors always propagate the execution ID.
 * Rejection-handler adaptation for tracked FITs applies only to ThreadPoolTaskExecutor beans.
 * Set fit4j.async.tracking.enabled=false to propagate the execution ID without tracking.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class EnableFit4jAsync(val executors: Array<String> = [])
