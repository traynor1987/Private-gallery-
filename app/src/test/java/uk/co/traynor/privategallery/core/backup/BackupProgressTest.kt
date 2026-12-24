package uk.co.traynor.privategallery.core.backup

import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class BackupProgressTest {
 @Test fun meterReportsOnlyActualReadBytesAndFlushesRemainder() {
  val updates=mutableListOf<Long>()
  val meter=BackupByteMeter{updates+=it}
  val input=BackupMeteredInput(ByteArrayInputStream(ByteArray(600_013)),meter)
  val buffer=ByteArray(65_536)
  assertEquals(0,input.read())
  while(input.read(buffer)>=0)Unit
  meter.flush();meter.flush()
  assertEquals(600_013L,updates.last());assertEquals(updates.sorted().distinct(),updates)
  assertTrue(updates.size in 2..4)
 }
 @Test fun boundedProgressNeverInventsOverallCompletion() {
  assertNull(BackupProgress(BackupWorkStage.READING_ARCHIVE,20).fraction)
  assertEquals(.25f,BackupProgress(BackupWorkStage.HASHING,25,100).fraction!!,0f)
  assertNull(BackupProgress(BackupWorkStage.ENCRYPTING,filesDone=1,totalFiles=2).fraction)
  assertThrows(IllegalArgumentException::class.java){BackupProgress(BackupWorkStage.VERIFYING,101,100)}
  assertThrows(IllegalArgumentException::class.java){BackupProgress(BackupWorkStage.ENCRYPTING,filesDone=2,totalFiles=1)}
 }
}
