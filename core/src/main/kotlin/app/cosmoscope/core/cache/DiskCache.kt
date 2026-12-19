package app.cosmoscope.core.cache

import java.io.File

/**
 * Size-capped LRU file cache. Thread-safe (coarse lock). Keys are relative paths such as
 * "DSS_color/3_0.jpg"; use [sanitize] for components built from URLs/ids. Writes are atomic.
 */
class DiskCache(private val root: File, maxBytes: Long) {
    private var maxBytes: Long = maxBytes
    private val lock = Any()
    private val index = LinkedHashMap<String, Long>(256, 0.75f, true) // access-ordered: eldest first
    private var totalBytes = 0L
    private var initialised = false

    fun get(key: String): ByteArray? {
        synchronized(lock) {
            ensureInit()
            val file = fileFor(key)
            if (!file.isFile) {
                index.remove(key)?.let { totalBytes -= it }
                return null
            }
            return try {
                val bytes = file.readBytes()
                index[key] = bytes.size.toLong() // touches access order
                file.setLastModified(System.currentTimeMillis())
                bytes
            } catch (e: java.io.IOException) {
                null
            }
        }
    }

    fun put(key: String, bytes: ByteArray) {
        synchronized(lock) {
            ensureInit()
            val file = fileFor(key)
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            try {
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(file)) {
                    file.delete()
                    if (!tmp.renameTo(file)) {
                        tmp.delete()
                        return
                    }
                }
            } catch (e: java.io.IOException) {
                tmp.delete()
                return
            }
            index.remove(key)?.let { totalBytes -= it }
            index[key] = bytes.size.toLong()
            totalBytes += bytes.size
            evictIfNeeded()
        }
    }

    fun remove(key: String) {
        synchronized(lock) {
            ensureInit()
            fileFor(key).delete()
            index.remove(key)?.let { totalBytes -= it }
        }
    }

    /** Changes the size limit; entries over the new limit are evicted straight away (least recently used first). */
    fun resize(newMaxBytes: Long) {
        require(newMaxBytes > 0) { "limit must be positive" }
        synchronized(lock) {
            ensureInit()
            maxBytes = newMaxBytes
            evictIfNeeded()
        }
    }

    /** Deletes every cached file. */
    fun clear() {
        synchronized(lock) {
            ensureInit()
            for (key in index.keys.toList()) fileFor(key).delete()
            index.clear()
            totalBytes = 0L
        }
    }

    fun sizeBytes(): Long {
        synchronized(lock) {
            ensureInit()
            return totalBytes
        }
    }

    private fun evictIfNeeded() {
        if (totalBytes <= maxBytes) return
        val target = (maxBytes * 0.9).toLong()
        val it = index.entries.iterator()
        while (it.hasNext() && totalBytes > target) {
            val e = it.next()
            fileFor(e.key).delete()
            totalBytes -= e.value
            it.remove()
        }
    }

    private fun ensureInit() {
        if (initialised) return
        initialised = true
        if (!root.isDirectory) { root.mkdirs(); return }
        val rootPath = root.toPath()
        val files = root.walkTopDown().filter { it.isFile }.toList()
        for (f in files.sortedBy { it.lastModified() }) { // oldest first = evicted first
            if (f.name.endsWith(".tmp")) { f.delete(); continue }
            val key = rootPath.relativize(f.toPath()).toString().replace(File.separatorChar, '/')
            index[key] = f.length()
            totalBytes += f.length()
        }
    }

    private fun fileFor(key: String): File {
        require(!key.contains("..")) { "bad cache key" }
        return File(root, key)
    }

    companion object {
        fun sanitize(s: String): String = s.replace(Regex("[^A-Za-z0-9._-]"), "_").take(120)
    }
}
