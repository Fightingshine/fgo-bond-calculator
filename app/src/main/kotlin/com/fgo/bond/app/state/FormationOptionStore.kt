package com.fgo.bond.app.state

import com.fgo.bond.core.model.BondSolverOption
import com.fgo.bond.core.model.FormationSetup
import com.fgo.bond.core.model.FormationSlotInput
import com.fgo.bond.core.model.HostConfig
import com.fgo.bond.core.model.SlotCustomBonus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

@Serializable
data class PersistedFormationState(
    val formation: FormationSetup = FormationSetup(List(6) { FormationSlotInput() }),
    val option: BondSolverOption = BondSolverOption(),
    val hosts: HostConfig = HostConfig(),
    val initializedSupportOnce: Boolean = false
)

class FormationOptionStore(private val directory: File) {
    private val file: File = File(directory, "formation_state.json")
    private val mutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun load(): PersistedFormationState = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!file.exists()) {
                return@withLock createFirstLaunchState()
            }
            val loaded = try {
                json.decodeFromString(PersistedFormationState.serializer(), file.readText(Charsets.UTF_8))
            } catch (_: IOException) {
                return@withLock createFirstLaunchState()
            } catch (_: SerializationException) {
                return@withLock createFirstLaunchState()
            } catch (_: IllegalArgumentException) {
                return@withLock createFirstLaunchState()
            }

            // Once a persisted formation file exists and loads cleanly, strictly preserve
            // 0 / 1 / multiple support slots without auto-refilling support.
            PersistedFormationState(
                formation = normalizeFormation(loaded.formation),
                option = normalizeOption(loaded.option),
                hosts = loaded.hosts,
                initializedSupportOnce = true
            )
        }
    }

    suspend fun save(state: PersistedFormationState) = withContext(Dispatchers.IO + NonCancellable) {
        mutex.withLock {
            val normalized = state.copy(
                formation = normalizeFormation(state.formation),
                option = normalizeOption(state.option),
                initializedSupportOnce = true
            )
            val payload = json.encodeToString(PersistedFormationState.serializer(), normalized)
                .toByteArray(Charsets.UTF_8)
            atomicWriteBytes(file, payload)
        }
    }

    private fun createFirstLaunchState(): PersistedFormationState = PersistedFormationState(
        formation = FormationSetup(List(6) { index -> FormationSlotInput(isSupport = index == 2) }),
        option = BondSolverOption(),
        hosts = HostConfig(),
        initializedSupportOnce = true
    )

    private fun normalizeFormation(formation: FormationSetup): FormationSetup {
        val slots = List(6) { index ->
            formation.slots.getOrNull(index) ?: FormationSlotInput()
        }
        return FormationSetup(slots)
    }

    private fun normalizeOption(option: BondSolverOption): BondSolverOption {
        val bonuses = List(6) { index ->
            option.svtBonus.getOrNull(index) ?: SlotCustomBonus()
        }
        return option.copy(
            svtBonus = bonuses,
            teapotTimes = option.teapotTimes.coerceIn(1, 3),
            maxServants = option.maxServants.coerceIn(1, 6),
            maxBond = option.maxBond.coerceIn(0, 15),
            maxCandidateTeams = option.maxCandidateTeams.coerceIn(1, 200),
            maxGrandServants = option.maxGrandServants?.coerceIn(0, 6)
        )
    }

    private fun atomicWriteBytes(target: File, bytes: ByteArray) {
        try {
            target.parentFile?.mkdirs()
            val temp = File(target.parentFile, "${target.name}.tmp")
            FileOutputStream(temp).use { fos ->
                fos.write(bytes)
                fos.flush()
                try {
                    fos.fd.sync()
                } catch (_: IOException) {
                    // Best-effort fsync on platforms/filesystems that support it.
                }
            }
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: IOException) {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } catch (_: IOException) {
            // Persistence failure should not crash UI interaction.
        }
    }
}
