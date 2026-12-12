package com.nuvio.tv.extensions

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.core.profile.ProfileScopedCredentialStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.runBlocking

@Module
@InstallIn(SingletonComponent::class)
internal object ExtensionProfileModule {
    @Provides
    @IntoSet
    fun extensionProfileCleanup(registry: dagger.Lazy<ExtensionRegistry>): ProfileScopedCredentialStore =
        object : ProfileScopedCredentialStore {
            override fun removeProfile(profileId: Int) {
                if (BuildConfig.FEATURE_MODULAR_EXTENSIONS) runBlocking { registry.get().deleteProfile(profileId) }
            }

            override fun clearAllProfiles() {
                if (BuildConfig.FEATURE_MODULAR_EXTENSIONS) runBlocking { registry.get().clearProfileData() }
            }
        }
}
