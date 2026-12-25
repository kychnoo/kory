package io.kychnoo.io.kory.google.shared.serialization

import kotlinx.serialization.json.Json

internal val json = Json {
    ignoreUnknownKeys = true
}