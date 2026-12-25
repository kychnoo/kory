package io.kory.core.exception

open class AIException(
    override val message: String,
    override val cause: Throwable? = null
) : KoryException(message, cause)