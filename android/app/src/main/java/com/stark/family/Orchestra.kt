package com.stark.family

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

class TaskStep(val n: Int, val agent: String, val task: String, val status: String, val result: String)

/** One big goal handed to the relay's orchestrator (M17) and what came back. Shown in the Command Center. */
class TaskRun(val id: String, val goal: String, val startedAt: Long) {
    var state by mutableStateOf("running")   // running | done | degraded | cancelled | stopped | failed
    var steps by mutableStateOf(listOf<TaskStep>())
    var pending by mutableStateOf(listOf<TaskStep>())   // steps that need MY yes (the relay never runs them)
    var answer by mutableStateOf("")
    var calls by mutableStateOf(0)
    var note by mutableStateOf("")
}

/**
 * Phone side of the orchestrator. The relay plans and runs bounded steps; anything that would send, delete, share, buy,
 * call or change settings comes back as "needs approval" and is only ever done through the normal chat, where the
 * phone's own confirmation dialog and kill switch still apply.
 */
object Orchestra {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    val runs = mutableStateListOf<TaskRun>()   // newest first, at most 10

    /** Emergency Stop pressed here: no new plan starts until Resume. */
    var halted by mutableStateOf(false)

    fun start(ctx: Context, goal: String) {
        val app = ctx.applicationContext
        val g = goal.trim().take(400)
        if (g.isEmpty()) return
        val p = Prefs(app)
        val run = TaskRun(UUID.randomUUID().toString().take(12), g, System.currentTimeMillis())
        runs.add(0, run)
        while (runs.size > 10) runs.removeAt(runs.size - 1)
        when {
            KillSwitch.on(app) -> { run.state = "stopped"; run.answer = "⛔ kill switch चालू है: कुछ नहीं चलेगा।"; return }
            halted -> { run.state = "stopped"; run.answer = "⏹ रोक चालू है। पहले ▶ दबाकर फिर से चालू कीजिए।"; return }
            p.relayUrl.isBlank() || p.token.isBlank() -> { run.state = "failed"; run.answer = "Relay सेट नहीं है (सेटिंग में URL और टोकन डालिए)।"; return }
        }
        scope.launch {
            val mem = try {
                MemoryRepo.get(app).relevant(g, "jarvis")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList<String>()
            }
            val j = RelayClient().orchestrateRun(p.relayUrl, p.token, g, run.id, mem)
            apply(run, j)
        }
    }

    private fun apply(run: TaskRun, j: JSONObject?) {
        if (j == null) {
            if (run.state == "running") {
                run.state = "failed"
                run.answer = "Relay से जवाब नहीं आया (शायद जाग रहा है या व्यस्त है)। थोड़ी देर बाद फिर कोशिश कीजिए।"
            }
            return
        }
        run.state = j.optString("state", "done")
        val st = j.optJSONArray("steps")
        run.steps = if (st == null) emptyList() else (0 until st.length()).mapNotNull { i ->
            val o = st.optJSONObject(i) ?: return@mapNotNull null
            TaskStep(o.optInt("n", i + 1), o.optString("agent"), o.optString("task"), o.optString("status", "—"), o.optString("result"))
        }
        run.pending = run.steps.filter { it.status == "needs_approval" }
        run.answer = j.optString("answer").ifBlank { j.optString("detail") }
        run.calls = j.optInt("llm_calls")
    }

    /** Stops this plan after the step it is on. */
    fun cancel(ctx: Context, run: TaskRun) {
        val p = Prefs(ctx.applicationContext)
        run.note = "रोकने की माँग भेजी; मौजूदा क़दम के बाद रुकेगा।"
        scope.launch { RelayClient().orchestrateCancel(p.relayUrl, p.token, run.id) }
    }

    /** Emergency Stop for every plan; new plans are refused until [resume]. */
    fun stopAll(ctx: Context) {
        val p = Prefs(ctx.applicationContext)
        halted = true
        runs.filter { it.state == "running" }.forEach { it.note = "⏹ सब रोकने की माँग भेजी।" }
        scope.launch { RelayClient().orchestrateStopAll(p.relayUrl, p.token) }
    }

    fun resume(ctx: Context) {
        val p = Prefs(ctx.applicationContext)
        halted = false
        scope.launch { RelayClient().orchestrateResume(p.relayUrl, p.token) }
    }

    fun dismiss(run: TaskRun, step: TaskStep) {
        run.pending = run.pending.filter { it.n != step.n }
    }
}
