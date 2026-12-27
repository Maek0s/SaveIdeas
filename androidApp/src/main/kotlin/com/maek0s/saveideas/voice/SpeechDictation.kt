package com.maek0s.saveideas.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.maek0s.saveideas.application.Dictation
import com.maek0s.saveideas.application.DictationProblem
import com.maek0s.saveideas.application.DictationState
import com.maek0s.saveideas.application.Transcript
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How long the last words may take to arrive after stopping. */
private const val LAST_WORDS_MILLIS = 3_000L

/** The recognizer is not meant to listen without end, so a forgotten one stops. */
private const val LISTENING_LIMIT_MILLIS = 300_000L

/** A pause this long ends a part, not the dictation. */
private const val PAUSE_MILLIS = 2_000

/** Enough to think about what comes next. */
private const val SILENCE_LIMIT_MILLIS = 20_000L

/** So that a recognizer that ends at once is not started without rest. */
private const val RESTART_WAIT_MILLIS = 100L

private const val BUSY_RETRIES = 3
private const val BUSY_WAIT_MILLIS = 300L

/**
 * Dictation with the speech recognizer of the phone, which may send the audio to its maker. The recognizer ends by
 * itself at every pause, so this starts it again until the user stops. It only listens while the screen is visible.
 */
internal class SpeechDictation private constructor(private val activity: ComponentActivity) : Dictation, DefaultLifecycleObserver {
    private val mutableState = MutableStateFlow(DictationState())
    override val state: StateFlow<DictationState> = mutableState.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private val permission = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) listen() else mutableState.value = DictationState(problem = DictationProblem.NotAllowed)
    }
    private var hints: List<String> = emptyList()
    private var session: Session? = null

    init {
        activity.lifecycle.addObserver(this)
    }

    override fun start(hints: List<String>) {
        if (session != null) return
        this.hints = hints
        mutableState.value = DictationState()
        val granted = activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) listen() else permission.launch(Manifest.permission.RECORD_AUDIO)
    }

    override fun stop() {
        session?.stop()
    }

    override fun cancel() {
        session?.close()
        mutableState.value = DictationState()
    }

    /** Another app may need the microphone, and Android takes it away from a hidden one. */
    override fun onStop(owner: LifecycleOwner) {
        session?.finish()
    }

    private fun listen() {
        if (session == null) session = Session().also(Session::begin)
    }

    private fun intent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_MILLIS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
            // Where it is supported, pauses do not even stop the recognizer.
            putExtra(
                RecognizerIntent.EXTRA_SEGMENTED_SESSION,
                RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
            )
            putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(hints))
        }
    }

    /** From the start to the stop of one dictation; once closed it ignores what the recognizer still says. */
    private inner class Session : RecognitionListener {
        private val recognizer = SpeechRecognizer.createSpeechRecognizer(activity)
        private val intent = intent()
        private var transcript = Transcript()
        private var stopping = false
        private var lastHeardAt = SystemClock.elapsedRealtime()
        private var busy = 0
        private val open get() = session === this

        fun begin() {
            // The microphone stops when the screen turns off, and nobody touches it while speaking.
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            mutableState.value = DictationState(listening = true)
            recognizer.setRecognitionListener(this)
            handler.postDelayed(::finish, LISTENING_LIMIT_MILLIS)
            recognizer.startListening(intent)
        }

        fun stop() {
            if (stopping) return
            stopping = true
            recognizer.stopListening()
            handler.postDelayed(::finish, LAST_WORDS_MILLIS)
        }

        fun close() {
            if (!open) return
            session = null
            handler.removeCallbacksAndMessages(null)
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            recognizer.destroy()
        }

        fun finish() = finish(null)

        private fun finish(problem: DictationProblem?) {
            if (!open) return
            close()
            val text = transcript.finish().text
            mutableState.value = DictationState(
                text = text,
                problem = problem ?: DictationProblem.NothingHeard.takeIf { text.isEmpty() },
            )
        }

        private fun show(next: Transcript) {
            transcript = next
            mutableState.value = DictationState(listening = true, text = next.text)
        }

        private fun endPart(results: Bundle?) {
            if (!open) return
            val part = results.best()
            if (!part.isNullOrBlank()) lastHeardAt = SystemClock.elapsedRealtime()
            show(transcript.finish(part))
        }

        /** The recognizer has stopped by itself: it goes on unless the user has finished or is silent for long. */
        private fun goOn() {
            if (!open) return
            val silence = SystemClock.elapsedRealtime() - lastHeardAt
            if (stopping || silence >= SILENCE_LIMIT_MILLIS) finish() else startAgain(RESTART_WAIT_MILLIS)
        }

        private fun startAgain(wait: Long) {
            handler.postDelayed({ if (open && !stopping) recognizer.startListening(intent) }, wait)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val part = partialResults.best()
            if (!open || part.isNullOrBlank()) return
            lastHeardAt = SystemClock.elapsedRealtime()
            busy = 0
            show(transcript.hearing(part))
        }

        override fun onResults(results: Bundle?) {
            endPart(results)
            goOn()
        }

        override fun onSegmentResults(segmentResults: Bundle) = endPart(segmentResults)

        override fun onEndOfSegmentedSession() = goOn()

        override fun onError(error: Int) {
            if (!open) return
            show(transcript.finish())
            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> goOn()
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                    if (stopping) finish() else if (busy++ < BUSY_RETRIES) startAgain(BUSY_WAIT_MILLIS) else finish(DictationProblem.Failed)
                else -> if (stopping && transcript.text.isNotEmpty()) finish() else finish(problemOf(error))
            }
        }

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    companion object {
        /** Null when the phone has no speech recognizer. Must be called while [activity] is being created. */
        fun on(activity: ComponentActivity): SpeechDictation? =
            if (SpeechRecognizer.isRecognitionAvailable(activity)) SpeechDictation(activity) else null
    }
}

private fun Bundle?.best(): String? = this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()

internal fun problemOf(error: Int): DictationProblem = when (error) {
    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> DictationProblem.NotAllowed
    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> DictationProblem.Offline
    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> DictationProblem.Language
    else -> DictationProblem.Failed
}
