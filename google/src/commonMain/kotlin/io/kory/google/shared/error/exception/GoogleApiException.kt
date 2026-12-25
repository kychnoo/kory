package io.kychnoo.io.kory.google.shared.error.exception

import io.kory.core.exception.AIException
import io.kory.core.exception.KoryProviderException
import io.kory.core.utils.mapper.Mapper

open class GoogleApiException(
    val code: Int,
    val status: String?,
    val reason: String?,
    message: String,
    cause: Throwable? = null
): AIException(message, cause), Mapper<KoryProviderException> {
    override fun map(): KoryProviderException = KoryProviderException(
        status = code,
        message = message,
    )
}