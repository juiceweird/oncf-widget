package io.github.juiceweird.oncfwidget.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap

/** Share a request only while it is actually in progress. Never cache a finished board. */
internal object LiveBoards {
    private data class Key(val origin: String, val network: Long?, val backupEnabled: Boolean)
    private val pending = ConcurrentHashMap<Key, CompletableDeferred<List<BoardEntry>?>>()

    suspend fun fetch(
        origin: String,
        network: Long?,
        backupEnabled: Boolean,
        request: suspend () -> List<BoardEntry>,
    ): List<BoardEntry> {
        val key = Key(origin, network, backupEnabled)
        while (true) {
            val mine = CompletableDeferred<List<BoardEntry>?>()
            val other = pending.putIfAbsent(key, mine)
            if (other != null) {
                // Another widget may have been removed or swapped mid-request.
                val board = other.await() ?: continue
                return board
            }
            try {
                val board = request()
                pending.remove(key, mine)
                mine.complete(board)
                return board
            } catch (e: Throwable) {
                pending.remove(key, mine)
                if (e is CancellationException) mine.complete(null) else mine.completeExceptionally(e)
                throw e
            }
        }
    }
}
