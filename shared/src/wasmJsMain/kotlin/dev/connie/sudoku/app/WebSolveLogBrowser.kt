package dev.connie.sudoku.app

import kotlin.JsFun
import kotlin.js.ExperimentalWasmJsInterop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

private const val WEB_SOLVE_LOG_PREFIX = "solve-log-active:"

@OptIn(ExperimentalWasmJsInterop::class)
@JsFun("(url, body, token) => { try { const xhr = new XMLHttpRequest(); xhr.open('POST', url, false); xhr.setRequestHeader('Content-Type', 'application/json'); xhr.setRequestHeader('Accept', 'application/json'); if (token) xhr.setRequestHeader('Authorization', 'Bearer ' + token); xhr.send(body); return xhr.status + '\\n' + (xhr.responseText || ''); } catch (e) { return '0\\n'; } }")
private external fun syncPost(url: String, body: String, token: String): String

internal object BrowserSolveLogStore : WebSolveLogStore {
    override fun read(puzzleId: String): String? = storageGet(WEB_SOLVE_LOG_PREFIX + puzzleId)

    override fun write(puzzleId: String, text: String) {
        storageSet(WEB_SOLVE_LOG_PREFIX + puzzleId, text)
    }

    override fun clear(puzzleId: String) {
        storageRemove(WEB_SOLVE_LOG_PREFIX + puzzleId)
    }
}

internal object BrowserSolveLogHttp : WebSolveLogHttp {
    override fun post(path: String, token: String?, body: String): WebSolveLogHttpResult {
        val raw = syncPost(path, body, token.orEmpty())
        val split = raw.indexOf('\n')
        val code = if (split < 0) 0 else raw.substring(0, split).toIntOrNull() ?: 0
        val response = if (split < 0) "" else raw.substring(split + 1)
        return WebSolveLogHttpResult(code, response)
    }
}

internal fun browserSolveLogs(): WebSolveLogs = WebSolveLogs(
    store = BrowserSolveLogStore,
    http = BrowserSolveLogHttp,
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    clock = { epochMillis() },
)
