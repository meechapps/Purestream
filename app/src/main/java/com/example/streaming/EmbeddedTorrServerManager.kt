package com.example.streaming

import android.content.Context
import androidx.core.content.ContextCompat
import go.Seq
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import torrServer.TorrServer
import java.io.File

const val DEFAULT_BUILTIN_TORRSERVER_PORT = 8090
const val LOCAL_BUILTIN_TORRSERVER_URL = "http://127.0.0.1:$DEFAULT_BUILTIN_TORRSERVER_PORT"

interface EmbeddedTorrServerRuntime {
    fun initContext(context: Context)
    fun startServer(dataDirPath: String)
    fun stopServer()
}

object GoTorrServerRuntime : EmbeddedTorrServerRuntime {
    override fun initContext(context: Context) {
        Seq.setContext(context.applicationContext)
    }

    override fun startServer(dataDirPath: String) {
        TorrServer.startTorrentServer(dataDirPath)
    }

    override fun stopServer() {
        TorrServer.stopTorrentServer()
    }
}

class EmbeddedTorrServerManager(
    appContext: Context,
    private val torrServerClient: TorrServerClient,
    private val runtime: EmbeddedTorrServerRuntime = GoTorrServerRuntime,
    private val serviceScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val startForegroundServiceHook: (Context) -> Unit = { ctx ->
        runCatching {
            ContextCompat.startForegroundService(ctx, EmbeddedTorrServerService.createStartIntent(ctx))
        }
    },
    private val stopForegroundServiceHook: (Context) -> Unit = { ctx ->
        runCatching {
            ctx.stopService(EmbeddedTorrServerService.createStartIntent(ctx))
        }
    },
) {
    private val appContext: Context = appContext.applicationContext
    private val mutex = Mutex()
    private val activeSessionKeys = linkedSetOf<String>()
    private var lastAppliedCacheSizeMb: Int? = null
    private var lastKnownVersion: String? = null

    suspend fun ensureRunning(cacheSizeMb: Int): StreamingServerInfo = mutex.withLock {
        startForegroundServiceHook(appContext)

        val existingVersion = torrServerClient.pingEchoOrNull(LOCAL_BUILTIN_TORRSERVER_URL)
        val version = if (existingVersion != null) {
            existingVersion
        } else {
            val dataDir = File(appContext.filesDir, "torrserver").apply { mkdirs() }
            withContext(Dispatchers.IO) {
                runCatching { runtime.initContext(appContext) }
            }
            serviceScope.launch {
                runCatching { runtime.startServer(dataDir.absolutePath) }
            }

            var readyVersion: String? = null
            val deadlineMs = System.currentTimeMillis() + 12_000L
            while (System.currentTimeMillis() < deadlineMs) {
                val echoed = torrServerClient.pingEchoOrNull(LOCAL_BUILTIN_TORRSERVER_URL)
                if (echoed != null) {
                    readyVersion = echoed
                    break
                }
                delay(200L)
            }
            readyVersion ?: throw StreamingServerRequestException(
                summary = "Built-in TorrServer did not respond on port $DEFAULT_BUILTIN_TORRSERVER_PORT.",
                rawDetails = "Timed out waiting for local TorrServer /echo after launching engine.",
                isUnreachable = true,
            )
        }

        lastKnownVersion = version
        if (lastAppliedCacheSizeMb != cacheSizeMb) {
            val applied = torrServerClient.applyCacheSizeMb(LOCAL_BUILTIN_TORRSERVER_URL, cacheSizeMb)
            if (applied) {
                lastAppliedCacheSizeMb = cacheSizeMb
            }
        }

        StreamingServerInfo(
            serverVersion = version,
            networkInterfaces = listOf("127.0.0.1"),
            hardwareAccelerations = emptyList(),
        )
    }

    suspend fun updateCacheSizeIfRunning(cacheSizeMb: Int) {
        mutex.withLock {
            if (lastAppliedCacheSizeMb == cacheSizeMb) return
            val alive = torrServerClient.pingEchoOrNull(LOCAL_BUILTIN_TORRSERVER_URL) != null
            if (alive && torrServerClient.applyCacheSizeMb(LOCAL_BUILTIN_TORRSERVER_URL, cacheSizeMb)) {
                lastAppliedCacheSizeMb = cacheSizeMb
            }
        }
    }

    suspend fun acquireSessionHold(sessionKey: String) {
        if (sessionKey.isBlank()) return
        mutex.withLock {
            activeSessionKeys += sessionKey
            startForegroundServiceHook(appContext)
        }
    }

    suspend fun releaseSessionHold(sessionKey: String) {
        if (sessionKey.isBlank()) return
        mutex.withLock {
            activeSessionKeys.remove(sessionKey)
            if (activeSessionKeys.isEmpty()) {
                stopForegroundServiceHook(appContext)
            }
        }
    }

    suspend fun stopAll() {
        mutex.withLock {
            activeSessionKeys.clear()
            stopForegroundServiceHook(appContext)
            withContext(Dispatchers.IO) {
                runCatching { runtime.stopServer() }
            }
            lastAppliedCacheSizeMb = null
        }
    }

    fun getLastKnownVersion(): String? = lastKnownVersion
}
