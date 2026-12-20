package io.github.lonemoonspace.dayloom.core.storage

import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart

/**
 * Copies of stored data that could not be read, kept in a folder of their own so that starting over never loses the
 * original. Each name keeps its newest [KEEP] copies; a copy identical to one already kept is not written again, because the
 * same unreadable file is met on every start. The folder stays on the phone: no cloud backup, and not moved to a new phone.
 * Calls do file IO and block, so run them off the main thread.
 * 读不出来的数据的副本，单独放在一个文件夹里，重新开始也不会丢掉原来的内容。每个名字只留最新的 [KEEP] 份；和已有副本一模一样的
 * 不再写，因为每次启动都会遇到同一个读不出来的文件。这个文件夹只留在本机：不做云备份，换机也不带走。调用会读写文件并阻塞，
 * 不要在主线程上调用。
 */
class Backups(private val dir: File) {
    private val lock = Any()

    /** Names whose file was started over and not yet acknowledged; null until read from the folder. / 文件被清空重来、还没确认的名字；从文件夹读出来之前为 null。 */
    private val markers = MutableStateFlow<Set<String>?>(null)

    /**
     * Names whose whole file was started over, until [acknowledge]d; kept as marker files so a restart does not lose them.
     * 整个文件被清空重来的名字，直到 [acknowledge]；用标记文件保存，重启也不会丢。
     */
    val startedOver: Flow<Set<String>> = markers
        .onStart { loadMarkers() }
        .filterNotNull()
        .flowOn(Dispatchers.IO)

    /**
     * Keeps [bytes] as the newest copy of [name]; false when it could not be written.
     * 把 [bytes] 存为 [name] 最新的一份副本；写不进去时返回 false。
     */
    fun keep(name: String, extension: String, bytes: ByteArray): Boolean = synchronized(lock) {
        try {
            dir.mkdirs()
            val copies = copiesOf(name, extension)
            if (copies.any { (_, file) -> file.readBytes().contentEquals(bytes) }) return true
            val number = (copies.maxOfOrNull { it.first } ?: 0) + 1
            // Written under another name first, so a cut-off write never looks like a finished copy. / 先写到别的名字，写到一半断了也不会被当成完整的副本。
            val partial = File(dir, "$name-$number.$extension.partial")
            partial.writeBytes(bytes)
            if (!partial.renameTo(File(dir, "$name-$number.$extension"))) {
                partial.delete()
                return false
            }
            (copies + (number to File(dir, "$name-$number.$extension")))
                .sortedByDescending { it.first }
                .drop(KEEP)
                .forEach { (_, file) -> file.delete() }
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    /** The copies kept for [name], oldest first. / [name] 留下的副本，从旧到新。 */
    fun copies(name: String, extension: String): List<File> = synchronized(lock) {
        copiesOf(name, extension).sortedBy { it.first }.map { it.second }
    }

    /**
     * Records that [name]'s whole file was started over, so the user is told. / 记下 [name] 的整个文件被清空重来了，好告诉用户。
     */
    fun markStartedOver(name: String) = synchronized(lock) {
        try {
            dir.mkdirs()
            File(dir, name + MARKER).createNewFile()
        } catch (_: IOException) {
            // Only the notice is lost; the copy is already kept. / 只是少一条提示，副本已经存好了。
        }
        markers.value?.let { markers.value = it + name }
    }

    /** The user has seen the notice about [name]. / 用户已经看过关于 [name] 的提示。 */
    fun acknowledge(name: String) = synchronized(lock) {
        File(dir, name + MARKER).delete()
        markers.value = (markers.value ?: readMarkers()) - name
    }

    private fun copiesOf(name: String, extension: String): List<Pair<Int, File>> {
        val pattern = Regex("^" + Regex.escape(name) + "-(\\d+)\\." + Regex.escape(extension) + "$")
        return dir.listFiles().orEmpty().mapNotNull { file ->
            pattern.matchEntire(file.name)?.groupValues?.get(1)?.toIntOrNull()?.let { it to file }
        }
    }

    /**
     * Reads the marker files once, under the lock, so a file damaged while they are being read is never missed.
     * 在锁内只读一次标记文件，读的同时有文件坏掉也不会漏掉。
     */
    private fun loadMarkers() = synchronized(lock) {
        if (markers.value == null) markers.value = readMarkers()
    }

    private fun readMarkers(): Set<String> = synchronized(lock) {
        dir.listFiles().orEmpty().map { it.name }.filter { it.endsWith(MARKER) }.mapTo(mutableSetOf()) { it.removeSuffix(MARKER) }
    }

    companion object {
        /** Copies kept per name. / 每个名字留几份副本。 */
        const val KEEP = 3

        /** The folder under the app's files directory. / 在 App 的 files 目录下的文件夹名。 */
        const val FOLDER = "unreadable"

        private const val MARKER = ".started-over"
    }
}
