package com.iappsecure.marec

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Sink for captured facts.
 *
 * Every event is written twice:
 *   1. logcat under tag [TAG] — the primary channel the PC collector tails via
 *      `adb logcat -s MAREC:I`.
 *   2. an append-only JSONL file in app-private external storage
 *      (getExternalFilesDir) — survives logcat truncation and can be pulled with
 *      `adb pull` after a session.
 *
 * The device intentionally emits *raw facts*, not finished steps. All mapping to
 * the orchestrator's tool vocabulary (tap_by_description, fill_and_submit, …)
 * happens on the PC in mapping.py, where it is easy to iterate.
 */
object EventEmitter {

    const val TAG = "MAREC"
    private const val FILE_NAME = "recording.jsonl"

    @Volatile private var logFile: File? = null

    fun init(ctx: Context) {
        val dir = ctx.getExternalFilesDir(null)
        if (dir != null) {
            logFile = File(dir, FILE_NAME)
        }
    }

    /** Emit a control marker (session boundaries, manual marks). */
    fun control(kind: String, extra: JSONObject? = null) {
        val o = JSONObject()
        o.put("type", "control")
        o.put("kind", kind)
        o.put("t", android.os.SystemClock.uptimeMillis())
        if (extra != null) {
            for (k in extra.keys()) o.put(k, extra.get(k))
        }
        write(o)
    }

    fun write(o: JSONObject) {
        val line = o.toString()
        Log.i(TAG, line)
        val f = logFile ?: return
        try {
            FileOutputStream(f, /* append = */ true).use { out ->
                out.write((line + "\n").toByteArray(Charsets.UTF_8))
            }
        } catch (e: Exception) {
            Log.w(TAG, "file append failed: ${e.message}")
        }
    }

    /** Truncate the JSONL file at the start of a fresh session. */
    fun reset() {
        val f = logFile ?: return
        try {
            FileOutputStream(f, /* append = */ false).use { /* truncate */ }
        } catch (_: Exception) {
        }
    }
}
