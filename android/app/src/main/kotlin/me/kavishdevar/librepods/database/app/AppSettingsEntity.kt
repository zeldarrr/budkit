package me.kavishdevar.librepods.database.app

import android.bluetooth.le.ScanSettings
import androidx.annotation.FloatRange
import androidx.compose.ui.graphics.Color
import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.PrimaryKey
import com.materialkolor.PaletteStyle
import me.kavishdevar.librepods.data.app.AccessibilitySettings
import me.kavishdevar.librepods.data.app.ColorStyle
import me.kavishdevar.librepods.data.app.IslandSettings
import me.kavishdevar.librepods.data.app.Look
import me.kavishdevar.librepods.data.app.NightTheme
import me.kavishdevar.librepods.data.app.ProximityCardSettings

@Entity
data class AppSettingsEntity(
    @PrimaryKey
    val id: Int = 0,

    @ColumnInfo(defaultValue = "System")
    val nightMode: NightTheme = NightTheme.System,

    // The column defaults only apply to rows from before a column existed, so they stay as they were.
    // The Kotlin defaults are what a new install gets.
    @ColumnInfo(defaultValue = "Default")
    val colorStyle: ColorStyle = ColorStyle.Wallpaper,

    @ColumnInfo(defaultValue = "TonalSpot")
    val paletteStyle: PaletteStyle = PaletteStyle.TonalSpot,

    val overrideMaterialColor: Color = Color(0xFF007AFF),

    @ColumnInfo(defaultValue = "0")
    @FloatRange(-1.0, 1.0) val contrastLevel: Double = 0.0,

    @ColumnInfo(defaultValue = "0")
    val amoledMode: Boolean = false,

    @ColumnInfo(defaultValue = "X'BFFF'")
    val look: Look = Look(),

    // not a choice anymore, but removing a column needs a migration
    @ColumnInfo(defaultValue = "0")
    val useHighestRefreshRate: Boolean = false,

    @ColumnInfo(defaultValue = "0")
    val debugMode: Boolean = false,

    @ColumnInfo(defaultValue = "1")
    val bleScanMode: Int = ScanSettings.SCAN_MODE_BALANCED,

    @ColumnInfo(defaultValue = "250")
    val bleReportDelay: Long = 250L,

    /** Stops what plays at night after this many minutes without touching the phone, 0 to never do it. */
    @ColumnInfo(defaultValue = "0")
    val sleepStopMinutes: Int = 0,

    @ColumnInfo(defaultValue = "1")
    val swipeAnywhereForBack: Boolean = true,

    @ColumnInfo(defaultValue = "X'BFFF'")
    val accessibilitySettings: AccessibilitySettings = AccessibilitySettings(),

    @ColumnInfo(defaultValue = "X'BFFF'")
    val islandSettings: IslandSettings = IslandSettings(),

    @ColumnInfo(defaultValue = "X'BFFF'")
    val proximityCardSettings: ProximityCardSettings = ProximityCardSettings()
)
