package com.avtech.avbandix.data

import android.content.Context
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Process
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

sealed class ConnectResult {
    data class Connected(val client: DaemonClient, val version: String) : ConnectResult()
    data class Failed(val reason: Failure, val detail: String) : ConnectResult()
}

enum class Failure(val title: String) {
    NO_ROOT("Root access unavailable"),
    UNSUPPORTED("Unsupported device"),
    NO_MODEM("Qualcomm modem interface not found"),
    SELINUX("SELinux blocked the connection"),
    OTHER("Couldn't start the root helper"),
}

/** Starts the bundled GPL daemon with `su` and connects to its abstract socket. */
class RootSession(private val context: Context) {
    private var socket: LocalSocket? = null

    private val binary get() = File(context.filesDir, NAME)
    private val tokenFile get() = File(context.filesDir, "helper.token")
    private val errorFile get() = File(context.filesDir, "helper.log")

    private fun su(script: String): Pair<Int, String> {
        val p = try {
            ProcessBuilder("su").redirectErrorStream(true).start()
        } catch (e: IOException) {
            return -1 to "No 'su' binary on this device."
        }
        return try {
            p.outputStream.bufferedWriter().use { it.write(script + "\nexit\n") }
            // The root manager's grant prompt blocks here until the user answers.
            if (!p.waitFor(60, TimeUnit.SECONDS)) {
                p.destroy()
                -1 to "Timed out waiting for root permission."
            } else {
                p.exitValue() to p.inputStream.bufferedReader().readText().trim()
            }
        } catch (e: IOException) {
            p.destroy()
            -1 to (e.message ?: "su failed")
        }
    }

    fun connect(): ConnectResult {
        close()
        if ("arm64-v8a" !in android.os.Build.SUPPORTED_64_BIT_ABIS) {
            return ConnectResult.Failed(Failure.UNSUPPORTED, "The modem helper is ARM64 only.")
        }
        val (code, out) = su("id -u")
        if (code != 0 || out.lines().lastOrNull() != "0") {
            return ConnectResult.Failed(Failure.NO_ROOT, out.ifEmpty { "Root request was denied." })
        }
        val token = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        return try {
            su("pkill -9 -x $NAME 2>/dev/null; true")
            binary.delete()
            val rawBytes = context.assets.open(NAME).use { it.readBytes() }
            val elfBytes = if (rawBytes.size >= 4 && rawBytes[0] == 0x7F.toByte() && rawBytes[1] == 'E'.code.toByte() && rawBytes[2] == 'L'.code.toByte() && rawBytes[3] == 'F'.code.toByte()) {
                rawBytes
            } else {
                runCatching { android.util.Base64.decode(rawBytes, android.util.Base64.DEFAULT) }.getOrDefault(rawBytes)
            }
            binary.outputStream().use { it.write(elfBytes) }
            binary.setExecutable(true, false)
            tokenFile.writeText(token)
            errorFile.writeText("") // created by the app so it stays readable to it
            su(
                "setsid '${binary.absolutePath}' -uid ${Process.myUid()} -name $SOCKET " +
                    "-tokenfile '${tokenFile.absolutePath}' </dev/null >/dev/null 2>'${errorFile.absolutePath}' &"
            )
            awaitSocket(token)
        } catch (e: IOException) {
            ConnectResult.Failed(Failure.OTHER, e.message ?: "I/O error")
        }
    }

    private fun awaitSocket(token: String): ConnectResult {
        var last = "The helper did not open its socket."
        // Start-up runs several modem queries (each with its own timeout) before listening.
        repeat(60) {
            Thread.sleep(500)
            val log = runCatching { errorFile.readText() }.getOrDefault("")
            if ("discovery/open failed" in log) {
                return ConnectResult.Failed(
                    Failure.NO_MODEM,
                    "No QMI NAS service on QRTR. This needs a Qualcomm modem with a QRTR transport."
                )
            }
            if ("bind failed" in log) return ConnectResult.Failed(Failure.NO_MODEM, log.trim())
            val s = LocalSocket()
            try {
                s.connect(LocalSocketAddress(SOCKET, LocalSocketAddress.Namespace.ABSTRACT))
                s.soTimeout = 30_000
                val client = DaemonClient(s.inputStream.bufferedReader(), s.outputStream.bufferedWriter(), token)
                val hello = client.request("query")
                socket = s
                return ConnectResult.Connected(client, hello.version)
            } catch (e: IOException) {
                runCatching { s.close() }
                last = e.message ?: last
                if (last.contains("Permission denied", ignoreCase = true)) {
                    return ConnectResult.Failed(Failure.SELINUX, "The helper is running, but SELinux does not let this app talk to it.")
                }
            }
        }
        val log = runCatching { errorFile.readText().trim() }.getOrDefault("")
        return ConnectResult.Failed(Failure.OTHER, log.ifEmpty { last })
    }

    /**
     * Adds `allow untrusted_app <root> unix_stream_socket connectto` with the
     * root solution's own tool. Lasts until reboot. Only runs on user request.
     */
    fun allowSocketRule(): Boolean = listOf("su", "magisk").map { domain ->
        val rule = "allow untrusted_app $domain unix_stream_socket connectto"
        su(
            "(for t in ksud /data/adb/ksud /data/adb/ksu/bin/ksud; do " +
                "command -v \$t >/dev/null 2>&1 && \$t sepolicy patch '$rule' >/dev/null 2>&1 && exit 0; done; " +
                "for t in magiskpolicy /data/adb/magisk/magiskpolicy; do " +
                "command -v \$t >/dev/null 2>&1 && \$t --live '$rule' >/dev/null 2>&1 && exit 0; done; exit 1)"
        ).first == 0
    }.any { it }

    fun close() {
        runCatching { socket?.close() }
        socket = null
    }

    /** Stops the root process as well as the socket. Blocking. */
    fun shutdown() {
        close()
        su("pkill -9 -x $NAME 2>/dev/null; true")
    }

    companion object {
        // Linux truncates process names to 15 characters; pkill -x relies on that.
        private const val NAME = "avbandix-daemon"
        private const val SOCKET = "avbandix_daemon"
    }
}
