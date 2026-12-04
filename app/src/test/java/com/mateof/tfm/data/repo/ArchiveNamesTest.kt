package com.mateof.tfm.data.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Archive names as the server recognises them, and the texts of the failures. */
class ArchiveNamesTest {

    @Test
    fun single_archives_and_volumes_are_archives() {
        listOf("a.zip", "b.RAR", "c.7z", "d.tar.gz", "e.part2.rar", "f.7z.003", "g.r01", "h.z01").forEach {
            assertTrue(it, ArchiveOperations.isArchiveName(it))
        }
    }

    @Test
    fun other_files_are_not_archives() {
        listOf("song.mp3", "notes.txt", "zip", "video.mkv", null).forEach {
            assertFalse(it.toString(), ArchiveOperations.isArchiveName(it))
        }
    }

    @Test
    fun the_extraction_folder_is_named_after_the_archive() {
        assertEquals("Peli", ArchiveOperations.baseName("Peli.part1.rar"))
        assertEquals("src", ArchiveOperations.baseName("src.tar.gz"))
        assertEquals("a", ArchiveOperations.baseName("a.7z.001"))
        assertEquals("Fotos", ArchiveOperations.baseName("Fotos.zip"))
    }

    @Test
    fun failures_are_explained_by_their_code() {
        assertEquals("La contraseña no es correcta", ArchiveOperations.errorText("wrong_password", "x"))
        assertEquals("boom", ArchiveOperations.errorText(null, "boom"))
        assertEquals("La operación falló", ArchiveOperations.errorText(null, null))
    }
}
