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
        assertEquals(name, AutoBackupSchedule.fileName(0L))
    }

    @Test
    fun `name matching is strict`() {
        assertTrue(AutoBackupSchedule.isBackupFile("finvault-backup-20261121-0230.fmb2"))
        assertFalse(AutoBackupSchedule.isBackupFile("finvault-backup-x.fmb2"))
        assertFalse(AutoBackupSchedule.isBackupFile("finvault-backup-manual-copy.fmb2.bak"))
        assertFalse(AutoBackupSchedule.isBackupFile("finvault-backup-20261121.fmb2"))
        assertFalse(AutoBackupSchedule.isBackupFile("my-own-notes.txt"))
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
}
