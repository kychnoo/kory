package io.kychnoo.io.kory.google.client.config

enum class GoogleAPIVersion(val pathSegment: String) {
    V1("v1"),
    V1BETA("v1beta"),
    V2("v2");

    override fun toString(): String = pathSegment
}