package dev.local.jatranslator.core

/** 收音狀態：用來分辨「沒收到資料」「收到靜音」「有聲音但辨識不出」。時間單位是秒 */
class SignalMonitor {
    enum class State { HEARING, NO_DATA, SILENT, UNRECOGNIZED }

    private var lastData = 0.0
    private var lastSound = 0.0
    private var lastText = 0.0
    private var soundSince: Double? = null // 這段聲音從什麼時候開始

    fun reset(now: Double) {
        lastData = now
        lastSound = now
        lastText = now
        soundSince = null
    }

    /** receivedData：上次呼叫後有沒有收到資料；peak：這段期間的最大音量 */
    fun update(receivedData: Boolean, peak: Float, textChanged: Boolean, now: Double): State {
        if (receivedData) lastData = now
        if (textChanged) lastText = now
        if (peak > 0.01f) {
            if (soundSince == null || now - lastSound > 3) soundSince = now
            lastSound = now
        }
        val since = soundSince
        return when {
            now - lastData > 3 -> State.NO_DATA
            now - lastSound > 3 -> State.SILENT
            since != null && now - since > 10 && now - lastText > 10 -> State.UNRECOGNIZED
            else -> State.HEARING
        }
    }
}
