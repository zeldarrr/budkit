package me.kavishdevar.librepods.database.app

import androidx.room3.Entity
import androidx.room3.PrimaryKey

@Entity
data class AppStateEntity(
    @PrimaryKey
    val id: Int = 0,

    // nothing uses it any more, but removing a column needs a migration
    val isPremium: Boolean = false,

    val hasCompletedOnboarding: Boolean = false,
    val lastVersionShown: String? = null,

    val hasConnectedToAACP: Boolean = false,
    val firstSuccessfulConnectionTime: Long? = null,

    val reviewPrompted: Boolean = false,

    // same
    val timeUntilFOSSPremiumExpiry: Long = 0L,
)
