package me.kavishdevar.librepods

import me.kavishdevar.librepods.core.data.EqBand
import me.kavishdevar.librepods.core.data.ParametricEq
import me.kavishdevar.librepods.core.data.SceneKind
import me.kavishdevar.librepods.core.data.StemPressType
import me.kavishdevar.librepods.core.devices.AppleSettings
import me.kavishdevar.librepods.repair.featuresOfShizuku
import org.junit.Assert.assertEquals
import org.junit.Test

class RepairsTest {
    @Test
    fun `nothing is asked when nothing needs it`() {
        assertEquals(emptyList<Int>(), AppleSettings().featuresOfShizuku(isRooted = false))
        // Android does it by itself unless it has to be exact
        val eq = ParametricEq(isEnabled = true, bands = listOf(EqBand(gain = 3f)))
        assertEquals(emptyList<Int>(), AppleSettings(parametricEq = eq).featuresOfShizuku(isRooted = false))
        assertEquals(emptyList<Int>(), AppleSettings(parametricEq = eq.copy(isExact = true, isEnabled = false)).featuresOfShizuku(isRooted = false))
    }

    @Test
    fun `only what is on is named`() {
        val scene = AppleSettings().scene(SceneKind.CINEMA).copy(apps = setOf("org.videolan.vlc"))
        val settings = AppleSettings(mediaSpatializerEnabled = true, cameraAction = StemPressType.LONG_PRESS).withScene(scene)
        assertEquals(
            listOf(R.string.media_spatializer, R.string.camera_remote, R.string.scenes),
            settings.featuresOfShizuku(isRooted = false)
        )
        // pictures work without it on a rooted phone
        assertEquals(listOf(R.string.media_spatializer, R.string.scenes), settings.featuresOfShizuku(isRooted = true))
    }
}
