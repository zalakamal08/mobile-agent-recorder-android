package com.iappsecure.marec

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Receives recording control over ADB:
 *
 *   adb shell am broadcast -a com.iappsecure.marec.RECORD_START
 *   adb shell am broadcast -a com.iappsecure.marec.RECORD_STOP
 *   adb shell am broadcast -a com.iappsecure.marec.RECORD_MARK --es label "logged in"
 *
 * RECORD_START truncates the JSONL file and flips the service into recording
 * mode; the accessibility service must already be enabled (see README).
 */
class ControlReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_START -> {
                EventEmitter.reset()
                RecorderService.recording = true
                EventEmitter.control("session_start")
                Log.i(EventEmitter.TAG, "recording STARTED")
            }
            ACTION_STOP -> {
                EventEmitter.control("session_stop")
                RecorderService.recording = false
                Log.i(EventEmitter.TAG, "recording STOPPED")
            }
            ACTION_MARK -> {
                val label = intent.getStringExtra("label") ?: ""
                EventEmitter.control("mark", org.json.JSONObject().put("label", label))
            }
        }
    }

    companion object {
        const val ACTION_START = "com.iappsecure.marec.RECORD_START"
        const val ACTION_STOP = "com.iappsecure.marec.RECORD_STOP"
        const val ACTION_MARK = "com.iappsecure.marec.RECORD_MARK"
    }
}
