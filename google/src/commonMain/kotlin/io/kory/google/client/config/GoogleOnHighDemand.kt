package io.kychnoo.io.kory.google.client.config

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

sealed interface GoogleOnHighDemand {
    data object ThrowException : GoogleOnHighDemand

    data class Retry(
        val retryCounts: Int = 5,
        val initialDelay: Duration = 500.milliseconds,
        val maxDelay: Duration = 4.seconds,
        val jitterFactor: Double = 0.25,
    ) : GoogleOnHighDemand {
        init {
            require(retryCounts >= 0) { "retryCounts must be >= 0" }
        }
    }
}