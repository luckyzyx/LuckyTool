package com.luckyzyx.luckytool.utils

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 备份目录保留策略的落盘回归测试：恢复前补拍把份数顶到上限时，
 * 淘汰既不能删掉正在恢复的目标快照，也不能删掉刚写好的那份。
 */
class LauncherBackupTransferEvictTest {

    private companion object {
        const val START = 1_767_225_600_000L
        const val HOUR = 3_600_000L
    }

    private val dirs = mutableListOf<File>()

    private fun tempDir(): File =
        Files.createTempDirectory("lt-backup-evict").toFile().also { dirs += it }

    private fun snapshotFile(dir: File, millis: Long, tag: LauncherSnapshotTag): File =
        File(dir, LauncherBackupUtils.backupFileName(millis, tag)).apply {
            writeBytes(ByteArray(16) { 1 })
        }

    @After
    fun cleanup() {
        dirs.forEach { it.deleteRecursively() }
    }

    @Test
    fun evictKeepsRestoreTargetAndNewPreRestoreSnapshotAtLimit() {
        val dir = tempDir()
        // 目录正好 20 份：12 份 auto + 8 份 manual
        val autos = (0 until 12).map { index ->
            snapshotFile(dir, START + index * HOUR, LauncherSnapshotTag.AUTO)
        }
        val manuals = (0 until 8).map { index ->
            snapshotFile(dir, START + 100 * HOUR + index * HOUR, LauncherSnapshotTag.MANUAL)
        }
        // 用户点恢复的正是最旧的那份 auto；补拍写出第 21 份 pre_restore
        val target = autos.first()
        val shot = snapshotFile(dir, START + 200 * HOUR, LauncherSnapshotTag.PRE_RESTORE)

        LauncherBackupTransfer.evict(dir, shot, target)

        val remaining = dir.listFiles().orEmpty().map { it.name }.toSet()
        assertEquals(LauncherBackupUtils.MAX_SNAPSHOTS, remaining.size)
        assertTrue("正在恢复的目标快照不能被淘汰", target.exists())
        assertTrue("刚写好的 pre_restore 不能被淘汰", shot.exists())
        assertFalse("超限的一份应由其余快照里最旧的 auto 承担", autos[1].exists())
        assertTrue(autos.drop(2).all { it.exists() })
        assertTrue(manuals.all { it.exists() })
    }

    @Test
    fun evictKeepsOldestNonAutoTargetWhenNoAutoExists() {
        val dir = tempDir()
        val manuals = (0 until 20).map { index ->
            snapshotFile(dir, START + index * HOUR, LauncherSnapshotTag.MANUAL)
        }
        val target = manuals.first()
        val shot = snapshotFile(dir, START + 100 * HOUR, LauncherSnapshotTag.PRE_RESTORE)

        LauncherBackupTransfer.evict(dir, shot, target)

        val remaining = dir.listFiles().orEmpty().map { it.name }.toSet()
        assertEquals(LauncherBackupUtils.MAX_SNAPSHOTS, remaining.size)
        assertTrue("正在恢复的目标快照不能被淘汰", target.exists())
        assertTrue(shot.exists())
        assertFalse(manuals[1].exists())
        assertTrue(manuals.drop(2).all { it.exists() })
    }

    @Test
    fun evictStillKeepsNewSnapshotWithoutProtectedTarget() {
        val dir = tempDir()
        val autos = (0 until 12).map { index ->
            snapshotFile(dir, START + index * HOUR, LauncherSnapshotTag.AUTO)
        }
        val manuals = (0 until 8).map { index ->
            snapshotFile(dir, START + 100 * HOUR + index * HOUR, LauncherSnapshotTag.MANUAL)
        }
        val shot = snapshotFile(dir, START + 200 * HOUR, LauncherSnapshotTag.MANUAL)

        LauncherBackupTransfer.evict(dir, shot, null)

        val remaining = dir.listFiles().orEmpty().map { it.name }.toSet()
        assertEquals(LauncherBackupUtils.MAX_SNAPSHOTS, remaining.size)
        assertTrue(shot.exists())
        assertFalse(autos.first().exists())
        assertTrue(autos.drop(1).all { it.exists() })
        assertTrue(manuals.all { it.exists() })
    }
}