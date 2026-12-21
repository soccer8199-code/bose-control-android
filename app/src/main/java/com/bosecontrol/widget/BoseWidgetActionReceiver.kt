package com.bosecontrol.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.bosecontrol.service.BoseActionService

class BoseWidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action.isNullOrBlank()) return
        BoseActionService.dispatch(context, intent)
    }
}
