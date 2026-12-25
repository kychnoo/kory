package io.kychnoo.io.kory.google.client.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal class GoogleConfigTest {

    @Test
    fun apiVersionExposesPathSegmentAndToString() {
        assertEquals("v1", GoogleAPIVersion.V1.pathSegment)
        assertEquals("v1beta", GoogleAPIVersion.V1BETA.pathSegment)
        assertEquals("v2", GoogleAPIVersion.V2.pathSegment)

        assertEquals("v1", GoogleAPIVersion.V1.toString())
        assertEquals("v1beta", GoogleAPIVersion.V1BETA.toString())
        assertEquals("v2", GoogleAPIVersion.V2.toString())
    }

    @Test
    fun aiFactoryUsesDefaults() {
        val config = GoogleConfig.ai()

        assertIs<GoogleConfig.AI>(config)
        assertEquals("https://generativelanguage.googleapis.com", config.baseUrl)
        assertEquals(GoogleAPIVersion.V1, config.apiVersion)
        assertEquals(GoogleOnHighDemand.Retry(), config.onHighDemandDefaultPolicy)
        assertEquals(
            "v1/models/gemini-2.0-flash:generateContent",
            config.generateContentPath("gemini-2.0-flash")
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1/models/gemini-2.0-flash:generateContent",
            config.generateContentUrl("gemini-2.0-flash")
        )
    }

    @Test
    fun aiFactoryUsesCustomValues() {
        val policy = GoogleOnHighDemand.ThrowException
        val config = GoogleConfig.ai(
            baseUrl = "https://example.com/",
            apiVersion = GoogleAPIVersion.V1BETA,
            onHighDemandDefault = policy
        )

        assertEquals("https://example.com/", config.baseUrl)
        assertEquals(GoogleAPIVersion.V1BETA, config.apiVersion)
        assertEquals(policy, config.onHighDemandDefaultPolicy)
        assertEquals(
            "https://example.com/v1beta/models/gemini:generateContent",
            config.generateContentUrl("gemini")
        )
    }

    @Test
    fun generateContentUrlTrimsRedundantSlashes() {
        val config = GoogleConfig.AI(baseUrl = "https://example.com/api///")

        assertEquals(
            "https://example.com/api/v1/models/gemini:generateContent",
            config.generateContentUrl("gemini")
        )
    }

    @Test
    fun vertexFactoryBuildsRegionalUrlAndPath() {
        val config = GoogleConfig.vertex(
            projectId = "my-project",
            location = "us-central1"
        )

        assertIs<GoogleConfig.Vertex>(config)
        assertEquals("https://us-central1-aiplatform.googleapis.com", config.baseUrl)
        assertEquals(GoogleAPIVersion.V1, config.apiVersion)
        assertEquals(GoogleOnHighDemand.Retry(), config.onHighDemandDefaultPolicy)
        assertEquals(
            "v1/projects/my-project/locations/us-central1/publishers/google/models/gemini-2.0-flash:generateContent",
            config.generateContentPath("gemini-2.0-flash")
        )
        assertEquals(
            "https://us-central1-aiplatform.googleapis.com/v1/projects/my-project/locations/us-central1/publishers/google/models/gemini-2.0-flash:generateContent",
            config.generateContentUrl("gemini-2.0-flash")
        )
    }

    @Test
    fun vertexFactoryUsesCustomApiVersionAndPolicy() {
        val config = GoogleConfig.Vertex(
            projectId = "proj",
            location = "europe-west4",
            apiVersion = GoogleAPIVersion.V2,
            onHighDemandDefaultPolicy = GoogleOnHighDemand.ThrowException
        )

        assertEquals("https://europe-west4-aiplatform.googleapis.com", config.baseUrl)
        assertEquals(GoogleAPIVersion.V2, config.apiVersion)
        assertEquals(GoogleOnHighDemand.ThrowException, config.onHighDemandDefaultPolicy)
        assertEquals(
            "v2/projects/proj/locations/europe-west4/publishers/google/models/gemini:generateContent",
            config.generateContentPath("gemini")
        )
    }

    @Test
    fun retryPolicyUsesDefaults() {
        val retry = GoogleOnHighDemand.Retry()

        assertEquals(5, retry.retryCounts)
        assertEquals(500.milliseconds, retry.initialDelay)
        assertEquals(4.seconds, retry.maxDelay)
        assertEquals(0.25, retry.jitterFactor)
    }

    @Test
    fun retryPolicyAllowsZeroRetries() {
        val retry = GoogleOnHighDemand.Retry(retryCounts = 0)

        assertEquals(0, retry.retryCounts)
    }

    @Test
    fun retryPolicyRejectsNegativeRetryCounts() {
        val error = assertFailsWith<IllegalArgumentException> {
            GoogleOnHighDemand.Retry(retryCounts = -1)
        }

        assertEquals("retryCounts must be >= 0", error.message)
    }

    @Test
    fun retryPolicyAcceptsCustomDurations() {
        val retry = GoogleOnHighDemand.Retry(
            retryCounts = 2,
            initialDelay = Duration.ZERO,
            maxDelay = 10.milliseconds,
            jitterFactor = 0.0
        )

        assertEquals(2, retry.retryCounts)
        assertTrue(retry.initialDelay == Duration.ZERO)
        assertEquals(10.milliseconds, retry.maxDelay)
        assertEquals(0.0, retry.jitterFactor)
    }

    @Test
    fun throwExceptionIsDataObject() {
        val first = GoogleOnHighDemand.ThrowException
        val second = GoogleOnHighDemand.ThrowException

        assertTrue(first === second)
    }
}
