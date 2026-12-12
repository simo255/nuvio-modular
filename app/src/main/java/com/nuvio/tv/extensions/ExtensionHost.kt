package com.nuvio.tv.extensions

import androidx.compose.runtime.staticCompositionLocalOf
import com.nuvio.extensions.ExtensionNetwork
import com.nuvio.tv.core.profile.ProfileManager
import javax.inject.Inject
import javax.inject.Singleton

internal const val EXTENSIONS_ROUTE = "modular-extensions"
internal const val EXTENSION_SCREEN = "extension/{extensionId}/{screenId}"

internal fun extensionRoute(id: String, screen: String): String = "extension/$id/$screen"

@Singleton
internal class ExtensionHost @Inject constructor(
    val registry: ExtensionRegistry,
    val profiles: ProfileManager
) {
    val network by lazy(::ExtensionNetwork)

    fun canUse(access: ExtensionAccess): Boolean =
        profiles.activeProfileId.value == access.profile &&
            registry.active(access.extension.manifest.id, access.profile) == access
}

internal val LocalExtensionHost = staticCompositionLocalOf<ExtensionHost?> { null }
internal val LocalExtensionNavigation = staticCompositionLocalOf<((String) -> Unit)?> { null }
