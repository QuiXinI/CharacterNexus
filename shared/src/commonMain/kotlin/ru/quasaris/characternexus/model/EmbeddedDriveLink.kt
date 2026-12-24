package ru.quasaris.characternexus.model

import kotlinx.serialization.Serializable

@Serializable
data class EmbeddedDriveLink(
    val fileId: String,
    val resourceKey: String? = null,
    val canonicalUuid: String = "",
    val accountKey: String = "",
    val accountEmail: String? = null
)
