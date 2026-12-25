package io.kychnoo.io.kory.google.generateContent.data

import io.kory.core.utils.mapper.DtoMapper
import io.kychnoo.io.kory.google.generateContent.dto.request.GoogleGenerateContentRequestDto
import io.kychnoo.io.kory.google.generateContent.io.GoogleGenerateContentContent

data class GoogleGenerateContentRequest(
    val model: String,
    val contents: List<GoogleGenerateContentContent>
) : DtoMapper<GoogleGenerateContentRequestDto> {
    override fun toDto(): GoogleGenerateContentRequestDto = GoogleGenerateContentRequestDto(
        model = model,
        contents = contents
    )
}