package com.nuvio.tv.extensions

import android.content.Context

internal object ScriptSandboxFactory {
    fun supported(): Boolean = false

    suspend fun open(context: Context): ScriptSandbox = error("Remote extensions are disabled in this variant")
}
