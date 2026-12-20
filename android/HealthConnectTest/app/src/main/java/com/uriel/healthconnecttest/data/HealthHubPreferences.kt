package com.uriel.healthconnecttest.data

import android.content.Context

/** Only the rollout switch is stored here, never health readings or credentials. */
object HealthHubPreferences {
    fun enabled(context: Context): Boolean = context.getSharedPreferences("health_hub", Context.MODE_PRIVATE)
        .getBoolean("enabled", false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences("health_hub", Context.MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply()
    }
}
