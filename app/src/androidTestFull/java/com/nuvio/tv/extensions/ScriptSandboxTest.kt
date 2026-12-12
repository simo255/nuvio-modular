package com.nuvio.tv.extensions

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ScriptSandboxTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun aTimedOutEvaluationCanBeClosedAndReplaced() = runBlocking {
        assumeTrue(ScriptSandboxFactory.supported())
        val sandbox = ScriptSandboxFactory.open(context)
        try {
            val failure = runCatching { withTimeout(400) { sandbox.evaluate("while (true) {}") } }.exceptionOrNull()
            assertTrue(failure is TimeoutCancellationException)
        } finally {
            sandbox.close()
        }
        ScriptSandboxFactory.open(context).use { assertEquals("ok", it.evaluate("'ok'")) }
    }

    @Test fun isolatesHaveNoAppOrBrowserNetworkGlobals() = runBlocking {
        assumeTrue(ScriptSandboxFactory.supported())
        ScriptSandboxFactory.open(context).use {
            assertEquals("undefined,undefined,undefined,undefined",
                it.evaluate("[typeof android, typeof fetch, typeof document, typeof require].join(',')"))
        }
    }
}
