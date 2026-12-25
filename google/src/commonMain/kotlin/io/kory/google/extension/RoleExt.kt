package io.kychnoo.io.kory.google.extension

import io.kory.core.message.Role

fun Role.toGoogleRole(): Role = when (this) {
    Role.System -> Role.custom("developer")
    Role.Assistant -> Role.custom("model")
    else -> this
}