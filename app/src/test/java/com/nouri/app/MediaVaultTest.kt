package com.nouri.app

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MediaVaultTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun saveBytesStoresAtomicallyAndResolvesWithinVault() {
        val vault = MediaVault(tempFolder.newFolder("media"))
        val payload = byteArrayOf(1, 2, 3, 4, 5)
        val rel = vault.saveBytes(MediaBucket.CUTOUTS, payload, extension = "webp", id = "dish-1")
        assertEquals("cutouts/dish-1.webp", rel)

        val resolved = vault.resolve(rel)
        assertNotNull(resolved)
        assertTrue(resolved!!.exists())
        assertArrayEquals(payload, resolved.readBytes())
        assertTrue(rel in vault.listRelativePaths())
    }

    @Test
    fun resolveRejectsPathTraversalAndAbsolutePaths() {
        val vault = MediaVault(tempFolder.newFolder("media"))
        assertNull(vault.resolve(null))
        assertNull(vault.resolve(""))
        assertNull(vault.resolve("../secrets.txt"))
        assertNull(vault.resolve("cutouts/../../etc/passwd"))
        assertNull(vault.resolve("/etc/passwd"))
        assertNull(vault.resolve("..\\outside.webp"))
    }

    @Test
    fun pruneOrphansDeletesOnlyUnreferencedOldFiles() {
        val vault = MediaVault(tempFolder.newFolder("media"))
        val kept = vault.saveBytes(MediaBucket.CUTOUTS, byteArrayOf(9), id = "kept")
        val oldOrphan = vault.saveBytes(MediaBucket.CUTOUTS, byteArrayOf(8), id = "orphan-old")
        val freshOrphan = vault.saveBytes(MediaBucket.TABLES, byteArrayOf(7), id = "orphan-fresh")

        val now = System.currentTimeMillis()
        vault.resolve(oldOrphan)!!.setLastModified(now - 2 * 60 * 60 * 1000L)
        vault.resolve(freshOrphan)!!.setLastModified(now - 5 * 60 * 1000L)

        val removed = vault.pruneOrphans(
            referencedRelativePaths = setOf(kept),
            nowMs = now,
            gracePeriodMs = 60 * 60 * 1000L
        )
        assertEquals(1, removed)
        assertTrue(vault.resolve(kept)!!.exists())
        assertFalse(vault.resolve(oldOrphan)!!.exists())
        assertTrue(vault.resolve(freshOrphan)!!.exists())
    }

    @Test
    fun eraseAllRemovesEntireMediaDirectory() {
        val vault = MediaVault(tempFolder.newFolder("media"))
        vault.saveBytes(MediaBucket.TABLES, byteArrayOf(1, 2), id = "table-1")
        vault.saveBytes(MediaBucket.STAMPS, byteArrayOf(3, 4), id = "stamp-1")
        assertEquals(2, vault.listRelativePaths().size)

        assertTrue(vault.eraseAll())
        assertTrue(vault.listRelativePaths().isEmpty())
    }
}
