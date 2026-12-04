package com.rollandostudio.universaltvcast.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executor
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

/**
 * Petites tâches réseau lancées en nombre (sondage du réseau, morceaux à télécharger, vidéos d'une page à vérifier),
 * sur les fils partagés d'entrée-sortie : aucun groupe de fils créé puis jeté à chaque appel.
 */
object Parallel {
    /** [n] tâches à la fois au plus. */
    fun executor(n: Int): Executor = Dispatchers.IO.limitedParallelism(n).asExecutor()

    /** Tâche de fond isolée (sans limite propre). */
    fun background(block: () -> Unit) = Dispatchers.IO.asExecutor().execute(block)

    /** [items] traités en parallèle ([n] à la fois), résultats dans l'ordre ; une erreur d'une tâche est relancée. */
    fun <T, R> map(items: List<T>, n: Int, f: (T) -> R): List<R> {
        val ex = executor(n)
        return items.map { CompletableFuture.supplyAsync({ f(it) }, ex) }.map { it.join() }
    }

    /**
     * Un lot de tâches ([n] à la fois) qu'on attend ensemble : [add] en ajoute (même depuis une tâche du lot),
     * [await] attend la fin de toutes, au plus [ms] ; celles qui n'ont pas commencé à temps sont abandonnées.
     */
    class Batch(n: Int) {
        private val ex = executor(n)
        private val tasks = ConcurrentLinkedQueue<FutureTask<Unit>>()

        fun add(block: () -> Unit) {
            val t = FutureTask(block)
            tasks += t
            ex.execute(t)
        }

        fun await(ms: Long) {
            val end = System.currentTimeMillis() + ms
            while (true) {
                val t = tasks.poll() ?: return
                val left = end - System.currentTimeMillis()
                if (left <= 0) { t.cancel(false); tasks.forEach { it.cancel(false) }; return }
                runCatching { t.get(left, TimeUnit.MILLISECONDS) }
            }
        }
    }
}
