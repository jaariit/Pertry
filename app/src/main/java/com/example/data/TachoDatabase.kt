package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import com.example.model.ActivityEvent
import com.example.model.ActivityType
import com.example.model.CompensationDebt
import com.example.model.FerrySession
import com.example.model.GpsPoint
import com.example.model.ShiftRecord
import kotlinx.coroutines.flow.Flow

class TachoTypeConverters {
    @TypeConverter
    fun fromActivityType(value: ActivityType): String = value.name

    @TypeConverter
    fun toActivityType(value: String): ActivityType =
        runCatching { ActivityType.valueOf(value) }.getOrDefault(ActivityType.REST)
}

@Dao
interface ActivityEventDao {
    @Query("SELECT * FROM activity_events ORDER BY startTimeMs ASC")
    fun observeAll(): Flow<List<ActivityEvent>>

    @Query("SELECT * FROM activity_events ORDER BY startTimeMs ASC")
    suspend fun getAllSnapshot(): List<ActivityEvent>

    @Query("SELECT * FROM activity_events WHERE endTimeMs IS NULL ORDER BY startTimeMs DESC LIMIT 1")
    suspend fun getActiveEvent(): ActivityEvent?

    @Query("SELECT * FROM activity_events WHERE startTimeMs >= :fromMs OR endTimeMs IS NULL OR endTimeMs >= :fromMs ORDER BY startTimeMs ASC")
    fun observeFrom(fromMs: Long): Flow<List<ActivityEvent>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: ActivityEvent): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(events: List<ActivityEvent>)

    @Update
    suspend fun update(event: ActivityEvent)

    @Delete
    suspend fun delete(event: ActivityEvent)

    @Query("DELETE FROM activity_events")
    suspend fun clearAll()
}

@Dao
interface ShiftRecordDao {
    @Query("SELECT * FROM shift_records ORDER BY startTimeMs DESC")
    fun observeAll(): Flow<List<ShiftRecord>>

    @Query("SELECT * FROM shift_records ORDER BY startTimeMs DESC")
    suspend fun getAllSnapshot(): List<ShiftRecord>

    @Query("SELECT * FROM shift_records WHERE endTimeMs IS NULL ORDER BY startTimeMs DESC LIMIT 1")
    fun observeActiveShift(): Flow<ShiftRecord?>

    @Query("SELECT * FROM shift_records WHERE endTimeMs IS NULL ORDER BY startTimeMs DESC LIMIT 1")
    suspend fun getActiveShift(): ShiftRecord?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(shift: ShiftRecord): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(shifts: List<ShiftRecord>)

    @Update
    suspend fun update(shift: ShiftRecord)

    @Delete
    suspend fun delete(shift: ShiftRecord)

    @Query("DELETE FROM shift_records")
    suspend fun clearAll()
}

@Dao
interface GpsPointDao {
    @Query("SELECT * FROM gps_points ORDER BY timestampMs ASC")
    fun observeAll(): Flow<List<GpsPoint>>

    @Query("SELECT * FROM gps_points WHERE timestampMs BETWEEN :startMs AND :endMs ORDER BY timestampMs ASC")
    fun observeRange(startMs: Long, endMs: Long): Flow<List<GpsPoint>>

    @Query("SELECT * FROM gps_points ORDER BY timestampMs ASC")
    suspend fun getAllSnapshot(): List<GpsPoint>

    @Query("SELECT * FROM gps_points ORDER BY timestampMs DESC LIMIT 1")
    suspend fun getLastPoint(): GpsPoint?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(point: GpsPoint): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(points: List<GpsPoint>)

    @Query("DELETE FROM gps_points")
    suspend fun clearAll()
}

@Dao
interface FerrySessionDao {
    @Query("SELECT * FROM ferry_sessions WHERE isActive = 1 ORDER BY restStartTimeMs DESC LIMIT 1")
    fun observeActiveSession(): Flow<FerrySession?>

    @Query("SELECT * FROM ferry_sessions WHERE isActive = 1 ORDER BY restStartTimeMs DESC LIMIT 1")
    suspend fun getActiveSession(): FerrySession?

    @Query("SELECT * FROM ferry_sessions ORDER BY restStartTimeMs DESC")
    suspend fun getAllSnapshot(): List<FerrySession>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: FerrySession): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(sessions: List<FerrySession>)

    @Update
    suspend fun update(session: FerrySession)

    @Query("DELETE FROM ferry_sessions")
    suspend fun clearAll()
}

@Dao
interface CompensationDebtDao {
    @Query("SELECT * FROM compensation_debts ORDER BY deadlineUtcMs ASC")
    fun observeAll(): Flow<List<CompensationDebt>>

    @Query("SELECT * FROM compensation_debts ORDER BY deadlineUtcMs ASC")
    suspend fun getAllSnapshot(): List<CompensationDebt>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(debt: CompensationDebt): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(debts: List<CompensationDebt>)

    @Update
    suspend fun update(debt: CompensationDebt)

    @Query("DELETE FROM compensation_debts")
    suspend fun clearAll()
}

@Database(
    entities = [
        ActivityEvent::class,
        ShiftRecord::class,
        GpsPoint::class,
        FerrySession::class,
        CompensationDebt::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(TachoTypeConverters::class)
abstract class TachoDatabase : RoomDatabase() {
    abstract fun activityEventDao(): ActivityEventDao
    abstract fun shiftRecordDao(): ShiftRecordDao
    abstract fun gpsPointDao(): GpsPointDao
    abstract fun ferrySessionDao(): FerrySessionDao
    abstract fun compensationDebtDao(): CompensationDebtDao

    companion object {
        @Volatile
        private var INSTANCE: TachoDatabase? = null

        fun getInstance(context: Context): TachoDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TachoDatabase::class.java,
                    "tahoborts_offline.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
