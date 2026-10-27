package com.nouri.app

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DraftPhotoCleanupTest {
    @get:Rule val temporary = TemporaryFolder()
    private val authority = "com.nouri.app.photos"
    private val now = 2_000_000_000_000L
    private fun photo(directory: File, name: String, old: Boolean = false): File = File(directory, name).apply {
        writeText("synthetic photo")
        check(setLastModified(now - if (old) ORPHAN_PHOTO_RETENTION_MS else 1000))
    }
    private fun draft(photo: File? = null, camera: File? = null) = CaptureDraft(date = "2026-10-27", mode = "photo",
        photoUri = photo?.let { "content://$authority/draft_photos/${it.name}" }, capturePath = camera?.absolutePath)

    @Test fun replacementRemovesOldPhotoOnlyAfterCallerCommitsNewDraft() {
        val root = temporary.newFolder("draft_photos")
        val old = photo(root, "old.jpg")
        val fresh = photo(root, "new.jpg")
        assertEquals(1, cleanupDraftPhotos(root, draft(old), draft(fresh), authority, now))
        assertFalse(old.exists())
        assertTrue(fresh.exists())
    }

    @Test fun activeSelectedAndPendingCameraPhotosNeverExpire() {
        val root = temporary.newFolder("draft_photos")
        val selected = photo(root, "selected.jpg", true)
        val camera = photo(root, "camera.jpg", true)
        assertEquals(0, cleanupDraftPhotos(root, null, draft(selected, camera), authority, now))
        assertTrue(selected.exists()); assertTrue(camera.exists())
    }

    @Test fun oldOrphansExpireButFreshInFlightFilesAndFutureTimestampsStay() {
        val root = temporary.newFolder("draft_photos")
        val orphan = photo(root, "orphan.jpg", true)
        val inFlight = photo(root, "inflight.jpg")
        val future = photo(root, "future.jpg").apply { check(setLastModified(now + 1000)) }
        assertEquals(1, cleanupDraftPhotos(root, null, null, authority, now))
        assertFalse(orphan.exists()); assertTrue(inFlight.exists()); assertTrue(future.exists())
    }

    @Test fun outsidePathsUnrelatedUrisAndNestedDirectoriesCannotBeDeleted() {
        val root = temporary.newFolder("draft_photos")
        val outside = photo(temporary.root, "original.jpg")
        val nested = File(root, "nested").apply { mkdir() }
        val nestedPhoto = photo(nested, "nested.jpg", true)
        val external = draft(camera = outside).copy(photoUri = "content://other.app/draft_photos/original.jpg")
        assertTrue(draftPhotoReferences(root, external, authority).isEmpty())
        assertEquals(0, cleanupDraftPhotos(root, external, null, authority, now))
        assertTrue(outside.exists()); assertTrue(nestedPhoto.exists())
        assertTrue(draftPhotoReferences(root, external.copy(photoUri = "content://$authority/draft_photos/%2e%2e/original.jpg"), authority).isEmpty())
    }

    @Test fun sharedPhotoReferenceSurvivesCameraReplacementAndMalformedUrisAreIgnored() {
        val root = temporary.newFolder("draft_photos")
        val shared = photo(root, "shared.jpg")
        val camera = photo(root, "camera.jpg")
        assertEquals(0, cleanupDraftPhotos(root, draft(shared), draft(shared, camera), authority, now))
        assertTrue(draftPhotoReferences(root, draft().copy(photoUri = "%broken URI"), authority).isEmpty())
    }
}
