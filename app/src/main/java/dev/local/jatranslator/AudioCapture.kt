package dev.local.jatranslator

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.ParcelFileDescriptor
import dev.local.jatranslator.core.PauseDetector
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.abs

const val SAMPLE_RATE = 16_000

/**
 * 擷取聲音（16 kHz、單聲道、16-bit PCM），寫進 pipe 給語音辨識讀。
 * 擷取和寫入分開兩個執行緒，辨識端不讀時擷取不會卡住。聲音只經過記憶體，不寫入儲存空間
 */
class AudioCapture(
    /** null：麥克風；否則擷取系統聲音 */
    private val projection: MediaProjection?,
    private val onFailure: () -> Unit,
) {
    /** 上次查詢後有沒有收到資料、這段期間的最大音量 */
    data class Level(val receivedData: Boolean, val peak: Float, val quietSeconds: Double)

    private val pauses = PauseDetector()

    /** 目前連續安靜幾秒 */
    @get:Synchronized
    val quietSeconds get() = pauses.quietSeconds

    @Volatile private var running = true
    @Volatile private var sink: Sink? = null
    private var record: AudioRecord? = null
    private var received = false
    private var peak = 0f

    private class Sink(val output: ParcelFileDescriptor) {
        val queue = ArrayBlockingQueue<ByteArray>(30) // 約 3 秒
        @Volatile var open = true
    }

    @Synchronized
    fun takeLevel(): Level = Level(received, peak, pauses.quietSeconds).also {
        received = false
        peak = 0f
    }

    @Synchronized
    private fun measured(value: Float) {
        received = true
        peak = maxOf(peak, value)
        pauses.add(value)
    }

    @SuppressLint("MissingPermission") // 開始前已由畫面要求過權限
    fun start() {
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val minimum = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        val builder = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minimum, CHUNK * 8))
        if (projection == null) {
            builder.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
        } else {
            builder.setAudioPlaybackCaptureConfig(
                AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build(),
            )
        }
        val audio = builder.build()
        record = audio
        audio.startRecording()
        thread(name = "capture") {
            val buffer = ByteArray(CHUNK)
            var filled = 0
            while (running) {
                val read = audio.read(buffer, filled, CHUNK - filled)
                if (read < 0) {
                    if (running) onFailure()
                    break
                }
                filled += read
                if (filled < CHUNK) continue
                filled = 0
                measured(peakOf(buffer))
                // 辨識端跟不上時丟掉，不累積延遲
                sink?.queue?.offer(buffer.copyOf())
            }
        }
    }

    /** 開一條新的 pipe，回傳讀取端。上一條會關掉 */
    fun openPipe(): ParcelFileDescriptor {
        closePipe()
        val (input, output) = ParcelFileDescriptor.createPipe()
        val created = Sink(output)
        sink = created
        thread(name = "pipe") {
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(output).use { stream ->
                    while (created.open) {
                        val chunk = created.queue.poll(200, TimeUnit.MILLISECONDS) ?: continue
                        stream.write(chunk)
                    }
                }
            } catch (_: IOException) {
                // 讀取端關掉了，下一次辨識會開新的 pipe
            }
        }
        return input
    }

    fun closePipe() {
        sink?.open = false
        sink = null
    }

    /** 只在主執行緒呼叫 */
    fun stop() {
        running = false
        closePipe()
        record?.let {
            runCatching { it.stop() }
            it.release()
        }
        record = null
    }

    private fun peakOf(bytes: ByteArray): Float {
        var max = 0
        var i = 0
        while (i + 1 < bytes.size) {
            val sample = ((bytes[i + 1].toInt() shl 8) or (bytes[i].toInt() and 0xFF)).toShort().toInt()
            max = maxOf(max, abs(sample))
            i += 2
        }
        return max / 32768f
    }

    private companion object {
        const val CHUNK = 3200 // 0.1 秒
    }
}
