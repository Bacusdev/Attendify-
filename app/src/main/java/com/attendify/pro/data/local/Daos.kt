package com.attendify.pro.data.local

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface StudentDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(s: StudentEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(list: List<StudentEntity>)
    @Query("SELECT * FROM students WHERE lrn = :lrn") suspend fun byLrn(lrn: String): StudentEntity?
    @Query("SELECT * FROM students WHERE qrToken = :token") suspend fun byToken(token: String): StudentEntity?
    @Query("SELECT * FROM students WHERE lrn LIKE :q || '%' OR lastName LIKE '%' || :q || '%' OR firstName LIKE '%' || :q || '%' ORDER BY lastName, firstName LIMIT 200")
    fun search(q: String): Flow<List<StudentEntity>>
    @Query("SELECT COUNT(*) FROM students WHERE schoolId = :schoolId AND enrollmentStatus = 'ENROLLED'")
    fun enrolledCount(schoolId: String): Flow<Int>
}

@Dao
interface AttendanceDao {
    /** Returns -1 when the unique (school, LRN, date, session) index rejects the row. */
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertIgnore(e: AttendanceEventEntity): Long

    @Query("SELECT * FROM attendance_events WHERE schoolId=:s AND lrn=:lrn AND attendanceDate=:d AND session=:sess LIMIT 1")
    suspend fun find(s: String, lrn: String, d: String, sess: String): AttendanceEventEntity?

    @Query("SELECT * FROM attendance_events WHERE syncStatus='PENDING' ORDER BY scanTimestampMillis LIMIT :limit")
    suspend fun pending(limit: Int): List<AttendanceEventEntity>

    @Query("UPDATE attendance_events SET syncStatus=:st, lastError=:err WHERE eventId=:id")
    suspend fun setStatus(id: String, st: String, err: String?)

    @Query("UPDATE attendance_events SET attempts=attempts+1, lastError=:err WHERE eventId=:id")
    suspend fun bumpAttempt(id: String, err: String?)

    @Query("UPDATE attendance_events SET status=:status WHERE schoolId=:s AND lrn=:lrn AND attendanceDate=:d AND session=:sess AND syncStatus='SYNCED'")
    suspend fun applyServerStatus(s: String, lrn: String, d: String, sess: String, status: String)

    @Query("UPDATE attendance_events SET syncStatus='PENDING', attempts=0 WHERE syncStatus='REJECTED'")
    suspend fun requeueRejected(): Int

    @Query("SELECT status AS status, COUNT(*) AS count FROM attendance_events WHERE schoolId=:s AND attendanceDate=:d AND session=:sess AND syncStatus IN ('PENDING','SYNCED') GROUP BY status")
    fun statusCounts(s: String, d: String, sess: String): Flow<List<StatusCount>>

    @Query("SELECT COUNT(*) FROM attendance_events WHERE syncStatus='PENDING'") fun pendingCount(): Flow<Int>
    @Query("SELECT COUNT(*) FROM attendance_events WHERE syncStatus='PENDING'") suspend fun pendingCountNow(): Int
}

@Dao
interface SessionStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(s: SessionStateEntity)
    @Query("SELECT closed FROM session_state WHERE id=:id") fun observeClosed(id: String): Flow<Boolean?>
}
