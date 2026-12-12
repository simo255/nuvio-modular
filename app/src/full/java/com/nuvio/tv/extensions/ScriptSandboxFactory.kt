package com.nuvio.tv.extensions

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.javascriptengine.IsolateStartupParameters
import androidx.javascriptengine.JavaScriptIsolate
import androidx.javascriptengine.JavaScriptSandbox
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal object ScriptSandboxFactory {
    private val permits = Semaphore(1)

    fun supported(): Boolean = Build.VERSION.SDK_INT >= 26 && Api26Sandbox.supported()

    suspend fun open(context: Context): ScriptSandbox {
        check(Build.VERSION.SDK_INT >= 26 && Api26Sandbox.supported()) {
            "This device has no supported JavaScript sandbox"
        }
        permits.acquire()
        try {
            val sandbox = Api26Sandbox.connect(context)
            return object : ScriptSandbox by sandbox {
                private val closed = AtomicBoolean()
                override fun close() {
                    if (closed.compareAndSet(false, true)) {
                        try {
                            sandbox.close()
                        } catch (_: Exception) {
                            android.util.Log.w("NuvioExtensions", "Unable to close an already failed extension sandbox")
                        } finally {
                            permits.release()
                        }
                    }
                }
            }
        } catch (failure: Exception) {
            permits.release()
            throw failure
        }
    }
}

@RequiresApi(26)
private object Api26Sandbox {
    fun supported(): Boolean = JavaScriptSandbox.isSupported()

    suspend fun connect(context: Context): ScriptSandbox {
        val sandbox = withTimeout(5_000) {
            JavaScriptSandbox.createConnectedInstanceAsync(context.applicationContext).await { it.close() }
        }
        try {
            check(sandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_MAX_HEAP_SIZE) &&
                sandbox.isFeatureSupported(JavaScriptSandbox.JS_FEATURE_ISOLATE_TERMINATION)) {
                "The device sandbox lacks mandatory resource controls"
            }
            val isolate = sandbox.createIsolate(IsolateStartupParameters().apply {
                setMaxHeapSizeBytes(24L * 1024 * 1024)
                setMaxEvaluationReturnSizeBytes(256 * 1024)
            })
            val runtime = AndroidScriptSandbox(sandbox, isolate)
            // WebView exposes its own android namespace for named data and messaging.
            // Nuvio uses neither. Fail closed before evaluating any package code.
            withTimeout(5_000) {
                check(runtime.evaluate("""
                    Object.defineProperty(globalThis, "android", {
                        value: undefined, configurable: false, writable: false
                    });
                    typeof android
                """.trimIndent()) == "undefined")
            }
            return runtime
        } catch (failure: Exception) {
            sandbox.close()
            throw failure
        }
    }
}

private class AndroidScriptSandbox(
    private val sandbox: JavaScriptSandbox,
    private val isolate: JavaScriptIsolate
) : ScriptSandbox {
    override suspend fun evaluate(source: String) = isolate.evaluateJavaScriptAsync(source).await()

    override fun close() {
        try {
            isolate.close()
        } finally {
            sandbox.close()
        }
    }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
private suspend fun <T> ListenableFuture<T>.await(onCancelResult: ((T) -> Unit)? = null): T =
    suspendCancellableCoroutine { continuation ->
        addListener({
            try {
                val value = get()
                if (onCancelResult == null) continuation.resume(value)
                else continuation.resume(value) { onCancelResult(value) }
            } catch (failure: ExecutionException) {
                continuation.resumeWithException(failure.cause ?: failure)
            } catch (failure: Exception) {
                continuation.resumeWithException(failure)
            }
        }, Runnable::run)
        // Let connection creation deliver its result so the cancellation handler can close it.
        if (onCancelResult == null) continuation.invokeOnCancellation { cancel(false) }
    }
