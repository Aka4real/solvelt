package com.solvelt.app.feature.pulse

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

class PulseGlanceReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PulseGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        PulseSyncWorker.schedulePeriodicSync(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        PulseSyncWorker.cancelPeriodicSync(context)
    }
}
