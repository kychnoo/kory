package io.kychnoo.io.kory.google.client.config

sealed interface GoogleConfig {
    val apiVersion: GoogleAPIVersion
    val baseUrl: String
    val onHighDemandDefaultPolicy: GoogleOnHighDemand

    fun generateContentPath(model: String): String
    fun generateContentUrl(model: String): String =
        "${baseUrl.trimEnd('/')}/${generateContentPath(model).trimStart('/')}"

    data class AI(
        override val baseUrl: String = "https://generativelanguage.googleapis.com",
        override val apiVersion: GoogleAPIVersion = GoogleAPIVersion.V1,
        override val onHighDemandDefaultPolicy: GoogleOnHighDemand = GoogleOnHighDemand.Retry(),
    ) : GoogleConfig {
        override fun generateContentPath(model: String): String =
            "${apiVersion.pathSegment}/models/$model:generateContent"
    }

    data class Vertex(
        val projectId: String,
        val location: String,
        override val apiVersion: GoogleAPIVersion = GoogleAPIVersion.V1,
        override val onHighDemandDefaultPolicy: GoogleOnHighDemand = GoogleOnHighDemand.Retry()
    ) : GoogleConfig {
        override val baseUrl: String = "https://$location-aiplatform.googleapis.com"

        override fun generateContentPath(model: String): String =
            "${apiVersion.pathSegment}/projects/$projectId/locations/$location/publishers/google/models/$model:generateContent"
    }

    companion object {
        fun ai(
            baseUrl: String = "https://generativelanguage.googleapis.com",
            apiVersion: GoogleAPIVersion = GoogleAPIVersion.V1,
            onHighDemandDefault: GoogleOnHighDemand = GoogleOnHighDemand.Retry()
        ): GoogleConfig = AI(baseUrl = baseUrl, apiVersion = apiVersion, onHighDemandDefaultPolicy = onHighDemandDefault)

        fun vertex(
            projectId: String,
            location: String,
            apiVersion: GoogleAPIVersion = GoogleAPIVersion.V1,
            onHighDemandDefault: GoogleOnHighDemand = GoogleOnHighDemand.Retry()
        ): GoogleConfig = Vertex(
                projectId = projectId,
                location = location,
                apiVersion = apiVersion,
                onHighDemandDefaultPolicy = onHighDemandDefault
            )
    }
}