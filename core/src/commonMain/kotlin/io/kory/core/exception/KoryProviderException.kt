package io.kory.core.exception

class KoryProviderException(
    val status: Int,
    override val message: String,
    override val cause: Throwable? = null,
) : AIException(message, cause)