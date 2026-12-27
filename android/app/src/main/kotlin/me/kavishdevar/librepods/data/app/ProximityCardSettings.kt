package me.kavishdevar.librepods.data.app

import kotlinx.serialization.Serializable

@Serializable
data class ProximityCardSettings(
    val requireBothBudsInCase: Boolean = true
)
