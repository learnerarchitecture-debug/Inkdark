package app.inkdark.reader.tts

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import java.util.UUID

/**
 * On-device text-to-speech wrapper. Speaks paragraphs as a queue of sentence-sized chunks so
 * pause/resume can pick up near the current position. Callbacks are marshalled to the main
 * thread; the engine is the system TTS service (InkDark never requests network voices and
 * sends no text off-device; any voice downloads are handled by the system TTS engine itself).
 */
class ReaderTts(context: Context) {

    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null

    var speaking by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    var available by mutableStateOf<Boolean?>(null)
        private set

    private var chunks: List<String> = emptyList()
    private var chunkIndex = 0
    private var session = ""
    private var rate = 1f
    private var pendingAction: (() -> Unit)? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            main.post {
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts
                    if (engine != null) {
                        runCatching {
                            val res = engine.setLanguage(Locale.getDefault())
                            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                                engine.setLanguage(Locale.US)
                            }
                        }
                        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                main.post {
                                    val parsed = parseId(utteranceId) ?: return@post
                                    if (parsed.first == session) chunkIndex = parsed.second
                                }
                            }

                            override fun onDone(utteranceId: String?) {
                                main.post {
                                    val parsed = parseId(utteranceId) ?: return@post
                                    if (parsed.first == session && parsed.second >= chunks.lastIndex) {
                                        speaking = false
                                        paused = false
                                        session = ""
                                    }
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                main.post { finishIfCurrent(utteranceId) }
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                main.post { finishIfCurrent(utteranceId) }
                            }
                        })
                    }
                    available = true
                } else {
                    available = false
                    speaking = false
                    paused = false
                    pendingAction = null
                }
                pendingAction?.invoke()
                pendingAction = null
            }
        }
    }

    private fun finishIfCurrent(utteranceId: String?) {
        val parsed = parseId(utteranceId) ?: return
        if (parsed.first == session) {
            speaking = false
            paused = false
            session = ""
        }
    }

    private fun parseId(id: String?): Pair<String, Int>? {
        if (id == null) return null
        val hash = id.lastIndexOf('#')
        if (hash <= 0) return null
        val idx = id.substring(hash + 1).toIntOrNull() ?: return null
        return id.substring(0, hash) to idx
    }

    /** Starts reading [paragraphs] from [startIndex], splitting long paragraphs into chunks. */
    fun speak(paragraphs: List<String>, startIndex: Int, speed: Float) {
        val built = ArrayList<String>()
        val from = startIndex.coerceIn(0, maxOf(0, paragraphs.lastIndex))
        for (i in from until paragraphs.size) {
            val trimmed = paragraphs[i].trim()
            if (trimmed.isEmpty()) continue
            splitIntoChunks(trimmed, 420, built)
            if (built.size >= 800) break
        }
        if (built.isEmpty()) return
        paused = false
        startChunks(built, speed)
    }

    private fun startChunks(list: List<String>, speed: Float) {
        val engine = tts
        if (available == false || engine == null) {
            speaking = false
            return
        }
        chunks = list
        chunkIndex = 0
        rate = speed.coerceIn(0.5f, 2.5f)
        session = UUID.randomUUID().toString()
        speaking = true
        val action = {
            if (speaking) {
                runCatching {
                    engine.setSpeechRate(rate)
                    list.forEachIndexed { i, text ->
                        val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                        engine.speak(text, mode, Bundle(), "$session#$i")
                    }
                }.onFailure {
                    speaking = false
                    paused = false
                }
            }
        }
        if (available == true) action() else pendingAction = action
    }

    fun pause() {
        if (!speaking) return
        speaking = false
        paused = true
        session = ""
        pendingAction = null
        runCatching { tts?.stop() }
    }

    fun resume() {
        if (speaking || !paused) return
        if (chunkIndex !in chunks.indices) {
            paused = false
            return
        }
        paused = false
        startChunks(chunks.drop(chunkIndex), rate)
    }

    fun stop() {
        speaking = false
        paused = false
        session = ""
        pendingAction = null
        runCatching { tts?.stop() }
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
    }

    private fun splitIntoChunks(text: String, max: Int, out: MutableList<String>) {
        if (text.length <= max) {
            out.add(text)
            return
        }
        val pieces = ArrayList<String>()
        for (line in text.split('\n')) {
            var rest = line.trim()
            if (rest.isEmpty()) continue
            while (rest.length > max) {
                val window = rest.substring(0, max)
                val sentence = window.lastIndexOfAny(charArrayOf('.', '!', '?', ';', '。', '！', '？'))
                val space = window.lastIndexOf(' ')
                val cut = when {
                    sentence > max / 3 -> sentence + 1
                    space > max / 3 -> space
                    else -> max
                }
                pieces.add(rest.substring(0, cut).trim())
                rest = rest.substring(cut).trim()
            }
            if (rest.isNotEmpty()) pieces.add(rest)
        }
        // Merge tiny fragments with neighbours so the engine flows naturally.
        val buffer = StringBuilder()
        for (p in pieces) {
            if (buffer.isNotEmpty() && buffer.length + 1 + p.length > max) {
                out.add(buffer.toString())
                buffer.setLength(0)
            }
            if (buffer.isNotEmpty()) buffer.append(' ')
            buffer.append(p)
        }
        if (buffer.isNotEmpty()) out.add(buffer.toString())
    }
}
