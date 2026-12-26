package us.areaz.elliptical.fitpro

import us.areaz.elliptical.fitpro.Protocol.Field
import us.areaz.elliptical.machine.Setting

/** The controller's field that sets each of the app's settings. */
internal val Setting.field get() = when (this) {
    Setting.INCLINE -> Field.TARGET_INCLINE
    Setting.RESISTANCE -> Field.TARGET_RESISTANCE
    Setting.FAN -> Field.FAN
}

/** And back again. Only for those three. */
internal val Field.setting get() = Setting.values().first { it.field == this }
