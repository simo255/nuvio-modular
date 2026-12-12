package com.nuvio.tv.extensions

import android.content.Context
import android.util.AtomicFile
import com.nuvio.extensions.ExtensionPackage
import com.nuvio.extensions.CatalogLink
import com.nuvio.extensions.MediaLibrary
import com.nuvio.extensions.parseLibrary
import com.nuvio.extensions.validateCatalog
import com.nuvio.extensions.Grants
import com.nuvio.extensions.Version
import com.nuvio.extensions.boundedJson
import com.nuvio.extensions.extensionJson
import com.nuvio.tv.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
internal data class ProfileGrant(
    val storageId: String = UUID.randomUUID().toString(),
    val authorization: String = UUID.randomUUID().toString(),
    val enabled: Boolean,
    val grants: Grants
)

@Serializable
internal data class InstalledExtension(
    val current: ExtensionPackage,
    val previous: ExtensionPackage? = null,
    val profiles: Map<Int, ProfileGrant> = emptyMap(),
    val catalogs: Map<Int, List<CatalogLink>> = emptyMap()
) {
    fun grant(profile: Int): ProfileGrant? = profiles[profile]?.takeIf {
        it.enabled && it.grants.covers(Grants.required(current.manifest))
    }
}

@Serializable
internal data class RegistrySnapshot(
    val extensions: Map<String, InstalledExtension> = emptyMap(),
    val repositories: List<String> = emptyList(),
    val safeMode: Boolean = false
)

internal data class ExtensionAccess(val extension: ExtensionPackage, val profile: Int, val approval: ProfileGrant)

@Singleton
internal class ExtensionRegistry @Inject constructor(@ApplicationContext context: Context) {
    private val root = File(context.noBackupFilesDir, "modular-extensions")
    private val registryFile = AtomicFile(File(root, "registry.json"))
    private val mutex = Mutex()
    private val snapshots = MutableStateFlow(RegistrySnapshot())
    val state = snapshots.asStateFlow()
    private var loaded = false

    suspend fun initialize() = access { Unit }

    fun active(id: String, profile: Int): ExtensionAccess? {
        val snapshot = state.value
        if (snapshot.safeMode || !BuildConfig.FEATURE_MODULAR_EXTENSIONS) return null
        val extension = snapshot.extensions[id] ?: return null
        val approval = extension.grant(profile) ?: return null
        return ExtensionAccess(extension.current, profile, approval)
    }

    suspend fun install(pkg: ExtensionPackage, profile: Int, expected: ExtensionPackage?) = access {
        require(profile == 1) { "Use the primary profile to install or update extensions" }
        val snapshot = state.value
        val id = pkg.manifest.id
        val installed = snapshot.extensions[id]
        check(installed?.current == expected) { "Installation changed while awaiting approval" }
        if (installed == null) {
            require(snapshot.extensions.size < 16) { "Extension installation limit reached" }
        } else {
            val current = installed.current
            require(current.source == pkg.source && current.publisherFingerprint == pkg.publisherFingerprint) {
                "Update source or publisher identity changed"
            }
            require(Version.parse(pkg.manifest.version) > Version.parse(current.manifest.version)) {
                "The source does not offer a newer version"
            }
        }
        val oldGrant = installed?.profiles?.get(profile)
        val newGrant = ProfileGrant(
            storageId = oldGrant?.storageId ?: UUID.randomUUID().toString(),
            enabled = oldGrant?.enabled ?: true,
            grants = Grants.required(pkg.manifest)
        )
        val profiles = installed?.profiles.orEmpty().mapValues { (_, grant) ->
            // Keep previous approvals independent of any permission accepted by the primary profile.
            grant.copy(authorization = UUID.randomUUID().toString())
        }
        save(snapshot.copy(extensions = snapshot.extensions +
            (id to InstalledExtension(pkg, installed?.current, profiles + (profile to newGrant)))))
    }

    suspend fun setEnabled(id: String, profile: Int, expected: ExtensionPackage, enabled: Boolean) = access {
        val snapshot = state.value
        val installed = checkNotNull(snapshot.extensions[id])
        check(installed.current == expected) { "Installation changed while awaiting approval" }
        val oldGrant = installed.profiles[profile]
        val grant = ProfileGrant(
            storageId = oldGrant?.storageId ?: UUID.randomUUID().toString(),
            enabled = enabled,
            grants = if (enabled) Grants.required(installed.current.manifest) else Grants(emptySet(), emptySet())
        )
        replace(snapshot, id, installed.copy(profiles = installed.profiles + (profile to grant),
            catalogs = installed.catalogs - profile))
    }

    suspend fun rollback(id: String, profile: Int, expected: ExtensionPackage) = access {
        require(profile == 1) { "Use the primary profile to roll back extensions" }
        val snapshot = state.value
        val installed = checkNotNull(snapshot.extensions[id])
        check(installed.current == expected)
        val previous = checkNotNull(installed.previous)
        val approvals = installed.profiles.mapValues { (_, grant) -> grant.copy(authorization = UUID.randomUUID().toString()) }
        replace(snapshot, id, installed.copy(current = previous, previous = null, profiles = approvals, catalogs = emptyMap()))
    }

    suspend fun uninstall(id: String, profile: Int, expected: ExtensionPackage) = access {
        require(profile == 1) { "Use the primary profile to uninstall extensions" }
        val snapshot = state.value
        val installed = checkNotNull(snapshot.extensions[id])
        check(installed.current == expected)
        save(snapshot.copy(extensions = snapshot.extensions - id))
        installed.profiles.values.forEach(::eraseData)
    }

    suspend fun deleteProfile(profile: Int) = access {
        val snapshot = state.value
        val removed = snapshot.extensions.values.mapNotNull { it.profiles[profile] }
        if (removed.isNotEmpty()) {
            val extensions = snapshot.extensions.mapValues { (_, entry) ->
                entry.copy(profiles = entry.profiles - profile, catalogs = entry.catalogs - profile)
            }
            save(snapshot.copy(extensions = extensions))
            removed.forEach(::eraseData)
        }
    }

    suspend fun clearProfileData() = access {
        val snapshot = state.value
        val removed = snapshot.extensions.values.flatMap { it.profiles.values }
        if (removed.isNotEmpty()) {
            val extensions = snapshot.extensions.mapValues { (_, entry) ->
                entry.copy(profiles = emptyMap(), catalogs = emptyMap())
            }
            save(snapshot.copy(extensions = extensions))
            removed.forEach(::eraseData)
        }
    }

    suspend fun setSafeMode(profile: Int, enabled: Boolean) = access {
        require(profile == 1)
        val snapshot = state.value
        val extensions = snapshot.extensions.mapValues { (_, entry) ->
            entry.copy(profiles = entry.profiles.mapValues { (_, grant) ->
                grant.copy(authorization = UUID.randomUUID().toString())
            })
        }
        save(snapshot.copy(safeMode = enabled, extensions = extensions))
    }

    suspend fun setRepository(profile: Int, url: String, add: Boolean) = access {
        require(profile == 1)
        val snapshot = state.value
        val repositories = if (add) (snapshot.repositories + url).distinct() else snapshot.repositories - url
        require(repositories.size <= 8) { "Repository limit reached" }
        save(snapshot.copy(repositories = repositories))
    }

    suspend fun publishCatalog(access: ExtensionAccess, links: List<CatalogLink>) = access {
        val id = access.extension.manifest.id
        check(active(id, access.profile) == access)
        validateCatalog(access.extension.manifest, links)
        val snapshot = state.value
        val installed = snapshot.extensions.getValue(id)
        if (installed.catalogs[access.profile].orEmpty() != links) {
            replace(snapshot, id, installed.copy(catalogs = installed.catalogs + (access.profile to links.toList())))
        }
    }

    suspend fun storage(access: ExtensionAccess, key: String, value: String?, write: Boolean): String? = access {
        require(active(access.extension.manifest.id, access.profile) == access &&
            "storage" in access.extension.manifest.permissions) { "Storage permission is unavailable" }
        require(key.matches(Regex("[a-zA-Z0-9_.-]{1,64}"))) { "Invalid storage key" }
        val file = storageFile(access.approval.storageId)
        val stored = read(file)?.let { extensionJson.decodeFromString<Map<String, String>>(it) }.orEmpty()
        if (!write) return@access stored[key]
        val updated = if (value == null) stored - key else stored + (key to value)
        val payload = extensionJson.encodeToString(updated).encodeToByteArray()
        require(updated.size <= 64 && payload.size <= 48 * 1024) { "Storage quota exceeded" }
        write(file, payload)
        value
    }

    private fun eraseData(grant: ProfileGrant) {
        storageFile(grant.storageId).delete()
        libraryFile(grant.storageId).delete()
    }

    private fun libraryFile(id: String): AtomicFile {
        UUID.fromString(id)
        return AtomicFile(File(root, "library-$id.bin"))
    }

    private fun checkLibrary(token: ExtensionAccess): String {
        check(active(token.extension.manifest.id, token.profile) == token)
        require("library.read" in token.extension.manifest.permissions)
        return token.approval.storageId
    }

    suspend fun library(token: ExtensionAccess): MediaLibrary = access {
        val id = checkLibrary(token)
        val file = libraryFile(id)
        try {
            parseLibrary(LibraryCipher.open(id, file.readFully()))
        } catch (missing: FileNotFoundException) {
            if (file.baseFile.exists()) throw missing
            MediaLibrary(emptyList())
        }
    }

    suspend fun replaceLibrary(token: ExtensionAccess, bytes: ByteArray?) = access {
        val id = checkLibrary(token)
        val file = libraryFile(id)
        if (bytes != null) parseLibrary(bytes)
        val snapshot = state.value
        val name = token.extension.manifest.id
        val installed = snapshot.extensions.getValue(name)
        val renewed = token.approval.copy(authorization = UUID.randomUUID().toString())
        replace(snapshot, name, installed.copy(profiles = installed.profiles + (token.profile to renewed),
            catalogs = installed.catalogs - token.profile))
        if (bytes == null) file.delete() else write(file, LibraryCipher.seal(id, bytes))
    }

    private fun storageFile(id: String): AtomicFile {
        UUID.fromString(id)
        return AtomicFile(File(root, "storage-$id.json"))
    }

    private suspend fun <T> access(block: () -> T): T = withContext(Dispatchers.IO) {
        check(BuildConfig.FEATURE_MODULAR_EXTENSIONS)
        mutex.withLock {
            if (!loaded) {
                val raw = read(registryFile)
                if (raw != null) snapshots.value = extensionJson.decodeFromString(boundedJson(raw, 12 * 1024 * 1024))
                loaded = true
            }
            block()
        }
    }

    private fun replace(snapshot: RegistrySnapshot, id: String, entry: InstalledExtension) =
        save(snapshot.copy(extensions = snapshot.extensions + (id to entry)))

    private fun save(snapshot: RegistrySnapshot) {
        val bytes = extensionJson.encodeToString(snapshot).encodeToByteArray()
        require(bytes.size <= 12 * 1024 * 1024) { "Extension registry size limit reached" }
        write(registryFile, bytes)
        snapshots.value = snapshot
    }

    private fun read(file: AtomicFile): String? {
        return try {
            file.openRead().bufferedReader().use { it.readText() }
        } catch (error: FileNotFoundException) {
            if (file.baseFile.exists()) throw error
            null
        }
    }

    private fun write(file: AtomicFile, bytes: ByteArray) {
        val output = file.startWrite()
        try {
            output.write(bytes)
            output.fd.sync()
            file.finishWrite(output)
        } catch (error: Exception) {
            file.failWrite(output)
            throw error
        }
    }
}
