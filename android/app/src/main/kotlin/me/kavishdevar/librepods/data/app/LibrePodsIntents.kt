package me.kavishdevar.librepods.data.app

/**
 * What can be sent to [me.kavishdevar.librepods.services.LibrePodsService], by the widgets and by other apps. It is
 * protected by the BLUETOOTH_CONNECT permission, which other apps also need. They have to be in the foreground, as for
 * any service.
 *
 * App functions do a lot more, see [me.kavishdevar.librepods.appfunctions.BaseLibrePodsAppFunctionService].
 */
object LibrePodsIntents {
    /** Connects the paired AirPods of [Extras.MAC_ADDRESS]. */
    const val ACTION_CONNECT = "me.kavishdevar.librepods.action.CONNECT"

    /** Changes to [Extras.ANC_MODE] the listening mode of the AirPods of [Extras.MAC_ADDRESS], or of the connected ones. */
    const val ACTION_SET_ANC_MODE = "me.kavishdevar.librepods.action.SET_ANC_MODE"

    object Extras {
        /** String */
        const val MAC_ADDRESS = "me.kavishdevar.librepods.extra.MAC_ADDRESS"

        /** Int: 1 is off, 2 noise cancellation, 3 transparency and 4 adaptive */
        const val ANC_MODE = "me.kavishdevar.librepods.extra.ANC_MODE"
    }
}
