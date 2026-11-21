package app.finman

import app.finman.backup.AutoBackupSchedule
import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupScheduleTest {

    private fun at(hour: Int, minute: Int): Calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    @Test
    fun `file name embeds a sortable timestamp`() {
        val name = AutoBackupSchedule.fileName(0L)
        assertTrue(name.startsWith("finvault-backup-"))
        assertTrue(name.endsWith(".fmb2"))
        assertTrue(AutoBackupSchedule.isBackupFile(name))
        // Epoch 0 in this JVM's zone formats consistently.
        assertEquals(name, AutoBackupSchedule.fileName(0L))
    }

    @Test
    fun `initial delay targets later today when the time is ahead`() {
        val now = at(9, 0)
        val delay = AutoBackupSchedule.initialDelayMillis(now, 22, 30)
        assertEquals(13L * 60 * 60 * 1000 + 30L * 60 * 1000, delay)
    }

    @Test
    fun `initial delay rolls to tomorrow when the time has passed`() {
        val now = at(23, 0)
        val delay = AutoBackupSchedule.initialDelayMillis(now, 2, 0)
        assertEquals(3L * 60 * 60 * 1000, delay)
    }

    @Test
    fun `prune keeps the newest backups and never touches other files`() {
        val names = listOf(
            "finvault-backup-20261101-0200.fmb2",
            "finvault-backup-20261103-0200.fmb2",
            "finvault-backup-20261102-0200.fmb2",
            "finvault-backup-20261104-0200.fmb2",
            "my-own-notes.txt",
            "finvault-backup-manual-copy.fmb2.bak",
        )
        val stale = AutoBackupSchedule.prune(names, 2)
        assertEquals(
            listOf("finvault-backup-20261102-0200.fmb2", "finvault-backup-20261101-0200.fmb2"),
            stale,
        )
        assertFalse(stale.any { it.contains("my-own") || it.endsWith(".bak") })
    }

    @Test
    fun `prune never deletes everything`() {
        val names = listOf("finvault-backup-20261101-0200.fmb2")
        assertEquals(emptyList<String>(), AutoBackupSchedule.prune(names, 0))
    }
}
