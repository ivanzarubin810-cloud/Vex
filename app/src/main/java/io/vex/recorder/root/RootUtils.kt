package io.vex.recorder.root

import java.io.File

/**
 * Runtime root detection and command helpers.
 *
 * Detection mirrors the heuristics used by RootBeer: check for `su` binaries in
 * common locations, for `su` on the PATH, and that `su -c id` actually returns a
 * root uid. This keeps the check dependency-free while remaining reliable on
 * Magisk and classic Superuser installations.
 */
object RootUtils {

    private val knownPaths = listOf(
        "/system/bin/su", "/system/xbin/su", "/sbin/su", "/vendor/bin/su",
        "/su/bin/su", "/data/adb/magisk/su", "/data/adb/su"
    )

    /** Attempts to run a command and returns its trimmed stdout+stderr, or null. */
    fun run(vararg cmd: String): String? = runCatching {
        val process = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val output = process.inputStream.readBytes().toString(Charsets.UTF_8).trim()
        process.waitFor()
        output
    }.getOrNull()

    fun hasSuBinary(): Boolean =
        knownPaths.any { File(it).canExecute() } ||
            run("which", "su")?.isNotBlank() == true

    fun isRooted(): Boolean = runCatching {
        val uid = run("su", "-c", "id") ?: run("su", "-c", "echo uid=\$UID")
        val explicitRoot = run("id")?.contains("uid=0")
        explicitRoot == true || uid?.contains("uid=0") == true
    }.getOrDefault(false)

    /** True when `su` itself is usable, regardless of who the caller is. */
    fun suAvailable(): Boolean = run("su", "-c", "echo ok") == "ok"

    /**
     * Discovers ALSA capture devices under /dev/snd/pcmC*D*c via su.
     * Returns full device paths such as "/dev/snd/pcmC0D0c".
     */
    fun listAlsaCaptureDevices(): List<String> {
        val out = run("su", "-c", "ls -1 /dev/snd/pcmC*D*c 2>/dev/null") ?: return emptyList()
        return out.lines()
            .map { it.trim() }
            .filter { it.endsWith("c") && it.isNotEmpty() }
            .distinct()
    }

    /** Human-readable description of the su implementation, when present. */
    fun suVersion(): String? =
        run("su", "-c", "magisk -v") ?: run("su", "--version") ?: run("su", "-c", "su -v")
}
