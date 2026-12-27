package me.kavishdevar.librepods.data.app

import kotlinx.serialization.Serializable

@Serializable
data class IslandSettings(
    // whether it opens by itself, instead of staying a pill
    val enableExpanded: Boolean = true,

    // only possible from the accessibility service, which can draw around the camera
    val keepCompactVisible: Boolean = false,

    val showListeningModeControl: Boolean = true
)
