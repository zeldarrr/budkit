package me.kavishdevar.librepods

import me.kavishdevar.librepods.presentation.navigation.Screen
import me.kavishdevar.librepods.presentation.screens.settings.SettingResult
import me.kavishdevar.librepods.presentation.screens.settings.searchSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsSearchTest {
    private val all = listOf(
        SettingResult("Surround", "Le son reste en place, égaliseur exact", Screen.Help, true),
        SettingResult("Égaliseur", null, Screen.Help, true),
        SettingResult("Fréquence cardiaque", null, Screen.Help, true)
    )

    private fun titles(query: String) = searchSettings(all, query).map { it.title }

    @Test
    fun `accents and capitals don't matter, and names come first`() = assertEquals(listOf("Égaliseur", "Surround"), titles("EGAL"))

    @Test
    fun `all the words have to be there`() {
        assertEquals(listOf("Surround"), titles("son place"))
        assertEquals(emptyList<String>(), titles("son cardiaque"))
    }

    @Test
    fun `nothing is found for nothing`() = assertEquals(emptyList<String>(), titles("  "))
}
