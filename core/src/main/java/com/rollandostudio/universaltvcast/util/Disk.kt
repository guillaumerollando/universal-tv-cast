package com.rollandostudio.universaltvcast.util

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Le fil des écritures différées : un seul pour tout le moteur (les écritures ne se marchent pas dessus). */
object Disk {
    val pool: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "tvcast-disk").apply { isDaemon = true }
    }

    /** Écrit [text] d'un coup : dans un fichier à côté, puis renommé (un arrêt brutal ne laisse pas un fichier coupé). */
    fun writeAtomic(f: File, text: String) {
        f.parentFile?.mkdirs()
        val tmp = File(f.path + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }
}

/**
 * Une écriture qu'on peut regrouper : [later] la note et elle part au plus tard [delayMs] après la première demande
 * (pas repoussée à chaque nouvelle demande : rien n'attend plus longtemps) ; [now] écrit tout de suite ce qui compte
 * (fin, pause, « vu ») et remplace ce qui attendait ; [flush] fait partir ce qui attend.
 *
 * Les écritures passent l'une après l'autre : une ancienne qui attendait ne peut pas écraser une plus récente.
 */
class DelayedWrite(private val delayMs: Long) {
    private val lock = Any()
    private val writing = Any()
    private var pending: (() -> Unit)? = null
    private var task: ScheduledFuture<*>? = null

    fun later(write: () -> Unit) = synchronized(lock) {
        pending = write
        if (task == null) task = Disk.pool.schedule({ flush() }, delayMs, TimeUnit.MILLISECONDS)
    }

    fun now(write: () -> Unit) = synchronized(writing) {
        take()
        runCatching(write)
        Unit
    }

    fun flush() = synchronized(writing) {
        take()?.let { runCatching(it) }
        Unit
    }

    /** Quelque chose attend-il d'être écrit ? */
    val waiting: Boolean get() = synchronized(lock) { pending != null }

    private fun take(): (() -> Unit)? = synchronized(lock) {
        val w = pending
        pending = null
        task?.cancel(false)
        task = null
        w
    }
}
