package com.mobixournal.render

import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.mobixournal.format.model.Stroke
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * High-accuracy handwriting recognizer powered by Google ML Kit Digital Ink Recognition.
 * Supports English as the primary language and includes major languages such as Italian,
 * Spanish, French, and German.
 */
object MlKitInkEngine {

    private const val TAG = "MlKitInkEngine"
    private val isDownloading = AtomicBoolean(false)
    private val cachedModels = ConcurrentHashMap<String, DigitalInkRecognitionModel>()
    private val cachedRecognizers = ConcurrentHashMap<String, DigitalInkRecognizer>()
    @Volatile private var isModelReady = false
    @Volatile private var lastAvailabilityCheckTime = 0L
    @Volatile private var lastAvailabilityResult = false
    private val modelReadyListeners = mutableListOf<() -> Unit>()
    /** Optional main-thread dispatch hook (used by JVM unit tests to verify off-main dispatch). */
    @Volatile internal var mainDispatcher: ((() -> Unit) -> Unit)? = null

    /** Major language tags supported for handwriting recognition. */
    val MAJOR_LANGUAGE_TAGS = listOf("en-US", "it-IT", "es-ES", "fr-FR", "de-DE")

    /**
     * Returns the list of active language tags, prioritizing English and Italian,
     * along with the device's default locale and other major languages.
     */
    fun activeLanguageTags(): List<String> {
        val deviceLocale = Locale.getDefault()
        val deviceTag = if (deviceLocale.country.isNotEmpty()) {
            "${deviceLocale.language}-${deviceLocale.country}"
        } else {
            deviceLocale.language
        }
        return (listOf(deviceTag, "en-US", "it-IT") + MAJOR_LANGUAGE_TAGS).distinct()
    }

    /**
     * Registers a listener to be invoked on the main thread when any model is downloaded and ready.
     */
    fun addOnModelReadyListener(listener: () -> Unit) {
        val invokeNow = synchronized(modelReadyListeners) {
            if (isModelReady) {
                true
            } else {
                if (modelReadyListeners.none { it === listener }) {
                    modelReadyListeners.add(listener)
                }
                false
            }
        }
        if (invokeNow) postToMain(listener)
    }

    /** Removes a previously registered model-ready listener so detached views are never retained. */
    fun removeOnModelReadyListener(listener: () -> Unit) {
        synchronized(modelReadyListeners) {
            modelReadyListeners.removeAll { it === listener }
        }
    }

    private fun postToMain(action: () -> Unit) {
        val dispatcher = mainDispatcher
        if (dispatcher != null) {
            dispatcher(action)
            return
        }
        val mainLooper = try {
            android.os.Looper.getMainLooper()
        } catch (_: Exception) {
            null
        }
        if (mainLooper == null || android.os.Looper.myLooper() == mainLooper) {
            action()
        } else {
            android.os.Handler(mainLooper).post(action)
        }
    }

    private fun notifyModelReady() {
        isModelReady = true
        val listeners = synchronized(modelReadyListeners) {
            val copy = ArrayList(modelReadyListeners)
            modelReadyListeners.clear()
            copy
        }
        if (listeners.isEmpty()) return
        postToMain {
            for (listener in listeners) {
                try { listener() } catch (_: Exception) {}
            }
        }
    }

    internal fun notifyModelReadyForTest() = notifyModelReady()

    internal fun resetModelReadyForTest() {
        synchronized(modelReadyListeners) {
            isModelReady = false
            modelReadyListeners.clear()
        }
        mainDispatcher = null
    }

    /**
     * Resolves the model identifier for a given language tag, falling back to base language if needed.
     */
    fun resolveModelIdentifier(tag: String): DigitalInkRecognitionModelIdentifier? {
        DigitalInkRecognitionModelIdentifier.fromLanguageTag(tag)?.let { return it }
        val baseLang = tag.substringBefore('-')
        if (baseLang.isNotEmpty() && baseLang != tag) {
            DigitalInkRecognitionModelIdentifier.fromLanguageTag(baseLang)?.let { return it }
        }
        return null
    }

    /**
     * Resolves the primary model identifier for the given locale or English fallback.
     */
    fun resolveModelIdentifier(locale: Locale = Locale.getDefault()): DigitalInkRecognitionModelIdentifier? {
        val fullTag = if (locale.country.isNotEmpty()) "${locale.language}-${locale.country}" else locale.language
        return resolveModelIdentifier(fullTag)
            ?: resolveModelIdentifier("en-US")
            ?: resolveModelIdentifier("it-IT")
    }

    private fun isMainThread(): Boolean =
        try {
            android.os.Looper.myLooper() != null && android.os.Looper.myLooper() == android.os.Looper.getMainLooper()
        } catch (_: Exception) {
            false
        }

    /**
     * Checks if at least one recognition model is available on device and ready for immediate inference.
     * Throttles remote checks so offline indexing never spends repetitive timeouts per word.
     */
    fun isAvailable(): Boolean {
        if (isModelReady) return true
        if (isMainThread()) return false
        val now = System.currentTimeMillis()
        if (now - lastAvailabilityCheckTime < 10_000L) {
            return lastAvailabilityResult
        }
        return try {
            val modelManager = RemoteModelManager.getInstance()
            val priorityTags = listOf("en-US", "it-IT")
            for (tag in priorityTags) {
                val model = getOrCreateModel(tag) ?: continue
                try {
                    val task = modelManager.isModelDownloaded(model)
                    val downloaded = Tasks.await(task, 250, TimeUnit.MILLISECONDS) == true
                    if (downloaded) {
                        lastAvailabilityCheckTime = now
                        lastAvailabilityResult = true
                        notifyModelReady()
                        return true
                    }
                } catch (_: Throwable) {}
            }
            lastAvailabilityCheckTime = now
            lastAvailabilityResult = false
            false
        } catch (_: Throwable) {
            lastAvailabilityCheckTime = now
            lastAvailabilityResult = false
            false
        }
    }

    /**
     * Asynchronously ensures the models for English, Italian, and the current locale are downloaded.
     */
    fun ensureModelDownloaded(onComplete: ((Boolean) -> Unit)? = null) {
        try {
            val modelManager = RemoteModelManager.getInstance()
            val tagsToDownload = listOf("en-US", "it-IT").let { base ->
                val devTag = Locale.getDefault().toLanguageTag()
                (base + devTag).distinct()
            }
            var anySuccess = false
            val remaining = java.util.concurrent.atomic.AtomicInteger(tagsToDownload.size)

            for (tag in tagsToDownload) {
                val model = getOrCreateModel(tag)
                if (model == null) {
                    if (remaining.decrementAndGet() == 0) onComplete?.invoke(anySuccess)
                    continue
                }
                modelManager.isModelDownloaded(model)
                    .addOnSuccessListener { downloaded ->
                        if (downloaded) {
                            anySuccess = true
                            notifyModelReady()
                            if (remaining.decrementAndGet() == 0) onComplete?.invoke(anySuccess)
                        } else {
                            Log.i(TAG, "Initiating ML Kit Digital Ink model download for $tag...")
                            modelManager.download(model, DownloadConditions.Builder().build())
                                .addOnSuccessListener {
                                    anySuccess = true
                                    notifyModelReady()
                                    Log.i(TAG, "ML Kit Digital Ink model download complete for $tag.")
                                    if (remaining.decrementAndGet() == 0) onComplete?.invoke(anySuccess)
                                }
                                .addOnFailureListener { e ->
                                    Log.w(TAG, "ML Kit Digital Ink model download failed for $tag", e)
                                    if (remaining.decrementAndGet() == 0) onComplete?.invoke(anySuccess)
                                }
                        }
                    }
                    .addOnFailureListener {
                        if (remaining.decrementAndGet() == 0) onComplete?.invoke(anySuccess)
                    }
            }
        } catch (_: Throwable) {
            onComplete?.invoke(false)
        }
    }

    /**
     * Recognizes text from a group of strokes forming a word or phrase, preferring the active
     * primary language model and falling back to secondary models only when no candidates match.
     */
    fun recognizeWord(strokes: List<Stroke>): List<String> {
        if (isMainThread()) {
            Log.w(TAG, "Cannot call Tasks.await on main thread; using fallback recognizer")
            return emptyList()
        }
        val recognizers = getAvailableRecognizers()
        if (recognizers.isEmpty()) return emptyList()
        val ink = buildInk(strokes) ?: return emptyList()

        for (recognizer in recognizers) {
            try {
                val result = Tasks.await(recognizer.recognize(ink), 1500, TimeUnit.MILLISECONDS)
                val candidates = result.candidates.take(5).mapNotNull { cand ->
                    cand.text.trim().takeIf { it.isNotEmpty() }
                }.distinct()
                if (candidates.isNotEmpty()) return candidates
            } catch (e: Exception) {
                Log.w(TAG, "ML Kit recognition error", e)
            }
        }
        return emptyList()
    }

    /**
     * Recognizes all words of a line concurrently on the primary model, only querying secondary
     * models for words that returned no candidates.
     */
    fun recognizeLine(words: List<List<Stroke>>): List<List<String>> {
        if (words.isEmpty()) return emptyList()
        if (isMainThread()) {
            Log.w(TAG, "Cannot call Tasks.await on main thread; using fallback recognizer")
            return List(words.size) { emptyList() }
        }
        val recognizers = getAvailableRecognizers()
        if (recognizers.isEmpty()) return List(words.size) { emptyList() }

        val inks = words.map { buildInk(it) }
        val results = MutableList<List<String>>(words.size) { emptyList() }
        for (recognizer in recognizers) {
            val pendingIndices = inks.indices.filter { idx -> inks[idx] != null && results[idx].isEmpty() }
            if (pendingIndices.isEmpty()) break
            try {
                val tasks = pendingIndices.map { idx -> recognizer.recognize(inks[idx]!!) }
                Tasks.await(Tasks.whenAllComplete(tasks), 2500, TimeUnit.MILLISECONDS)
                for (i in pendingIndices.indices) {
                    val task = tasks[i]
                    if (task.isSuccessful) {
                        val cands = task.result.candidates.take(5).mapNotNull { cand ->
                            cand.text.trim().takeIf { it.isNotEmpty() }
                        }.distinct()
                        if (cands.isNotEmpty()) results[pendingIndices[i]] = cands
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "ML Kit batch recognition error", e)
            }
        }
        return results
    }

    private fun getAvailableRecognizers(): List<DigitalInkRecognizer> {
        return try {
            val modelManager = RemoteModelManager.getInstance()
            val list = mutableListOf<DigitalInkRecognizer>()
            for (tag in activeLanguageTags()) {
                val model = getOrCreateModel(tag) ?: continue
                val existing = cachedRecognizers[tag]
                if (existing != null) {
                    list.add(existing)
                } else {
                    try {
                        val task = modelManager.isModelDownloaded(model)
                        if (Tasks.await(task, 100, TimeUnit.MILLISECONDS) == true) {
                            val options = DigitalInkRecognizerOptions.builder(model).build()
                            val newRecognizer = DigitalInkRecognition.getClient(options)
                            cachedRecognizers[tag] = newRecognizer
                            list.add(newRecognizer)
                        }
                    } catch (_: Throwable) {}
                }
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun buildInk(strokes: List<Stroke>): Ink? {
        if (strokes.isEmpty()) return null
        val inkBuilder = Ink.builder()
        var simTime = 0L

        for (stroke in strokes) {
            if (stroke.points.isEmpty()) continue
            val strokeBuilder = Ink.Stroke.builder()
            for (p in stroke.points) {
                strokeBuilder.addPoint(Ink.Point.create(p.x.toFloat(), p.y.toFloat(), simTime))
                simTime += 10L
            }
            inkBuilder.addStroke(strokeBuilder.build())
            simTime += 150L // Inter-stroke pause for natural gesture segmentation
        }
        val ink = inkBuilder.build()
        return if (ink.strokes.isEmpty()) null else ink
    }

    fun getOrCreateModel(tag: String = "en-US"): DigitalInkRecognitionModel? {
        cachedModels[tag]?.let { return it }
        val identifier = resolveModelIdentifier(tag) ?: return null
        val model = DigitalInkRecognitionModel.builder(identifier).build()
        cachedModels[tag] = model
        return model
    }
}
