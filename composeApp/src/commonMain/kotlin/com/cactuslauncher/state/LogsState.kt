package com.cactuslauncher.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cactuslauncher.game.GameService
import com.cactuslauncher.model.CrashDiagnosis
import com.cactuslauncher.ui.LauncherSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Build log viewer: follows the log file incrementally, crash diagnosis and the trial run without a suspect mod. */
class LogsState(
    private val game: GameService,
    private val scope: CoroutineScope,
    private val preferences: LauncherSettings,
    private val profiles: ProfilesState,
    private val messages: AppMessages,
) {
    var buildId by mutableStateOf<String?>(null)
    var lines by mutableStateOf<List<String>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    private class DiagnosisRequest(val showLoading: Boolean)

    private val diagnoses = mutableStateMapOf<String, CrashDiagnosis>()
    private val diagnosisRequests = mutableStateMapOf<String, DiagnosisRequest>()
    var recoveryBusy by mutableStateOf(false)
    var recoveryMessage by mutableStateOf<String?>(null)

    fun diagnosis(id: String): CrashDiagnosis? = diagnoses[id]

    fun diagnosisLoading(id: String): Boolean = diagnosisRequests[id]?.showLoading == true

    suspend fun loadDiagnosis(id: String, showLoading: Boolean = true) {
        if (!showLoading && id in diagnosisRequests) return
        val request = DiagnosisRequest(showLoading)
        diagnosisRequests[id] = request
        if (showLoading) {
            diagnoses.remove(id)
            recoveryMessage = null
        }
        try {
            val result = game.diagnoseBuild(id)
            if (diagnosisRequests[id] === request) diagnoses[id] = result
            messages.backgroundRecovered("crash-diagnosis")
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            messages.backgroundFailure("crash-diagnosis", "Не удалось разобрать причину вылета.", e)
        } finally {
            if (diagnosisRequests[id] === request) diagnosisRequests.remove(id)
        }
    }

    suspend fun follow(id: String) {
        loading = true
        error = null
        lines = emptyList()
        loadDiagnosis(id)
        val buffer = ArrayDeque<String>()
        var offset = 0L
        var checkpoint = -1L
        var first = true
        var diagnosisPending = false
        var nextDiagnosis = TimeSource.Monotonic.markNow() + 3.seconds
        try {
            while (currentCoroutineContext().isActive && buildId == id) {
                val chunk = game.buildLogChunk(id, offset, checkpoint)
                if (chunk.reset) buffer.clear()
                buffer.addAll(chunk.lines)
                while (buffer.size > MAX_LINES) buffer.removeFirst()
                if (first || chunk.reset || chunk.lines.isNotEmpty()) {
                    lines = buffer.toList()
                    diagnosisPending = true
                }
                first = false
                offset = chunk.nextOffset
                checkpoint = chunk.checkpoint
                loading = false
                if (diagnosisPending && (chunk.reset || nextDiagnosis.hasPassedNow())) {
                    loadDiagnosis(id, showLoading = false)
                    diagnosisPending = false
                    nextDiagnosis = TimeSource.Monotonic.markNow() + 3.seconds
                }
                delay(1500)
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            error = e.message ?: "Не удалось прочитать файл логов."
            loading = false
        }
    }

    fun tryRecovery(buildId: String, modFile: String, running: Boolean) {
        if (recoveryBusy || running) return
        recoveryBusy = true
        recoveryMessage = null
        scope.launch {
            try {
                game.launchRecoveryBuild(
                    buildId, modFile, preferences.memoryGb, profiles.launchAuthServer,
                    preferences.automaticMemory, preferences.autoJavaOptimization,
                )
                recoveryMessage = "Пробный запуск идёт без этого мода. Сборка и миры не менялись."
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { recoveryMessage = e.message ?: "Пробный запуск не удался." }
            finally {
                profiles.syncExternalAccount()
                recoveryBusy = false
            }
        }
    }

    fun openFile(buildId: String) {
        scope.launch {
            try { game.openBuildLogs(buildId) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Не удалось открыть файл логов." }
        }
    }

    private companion object {
        const val MAX_LINES = 2_000
    }
}
