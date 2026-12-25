package io.kychnoo.io.kory.google.extension

import io.kory.core.model.Model
import io.kychnoo.io.kory.google.shared.model.GoogleModel
import io.kychnoo.io.kory.google.shared.model.GoogleModelListResponse
import kotlin.jvm.JvmName

@JvmName("googleModelsToModels")
fun List<GoogleModel>.toModels() = map { it.toModel() }

fun GoogleModelListResponse.toModels(): List<Model> = models.map { it.toModel() }

@JvmName("modelResponsesToModels")
fun List<GoogleModelListResponse>.toModels(): List<Model> = flatMap { it.models.toModels() }