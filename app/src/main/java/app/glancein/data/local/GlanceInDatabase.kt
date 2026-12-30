package app.glancein.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Entity(tableName = "employees")
data class EmployeeEntity(
    @PrimaryKey val id: String,
    val employeeCode: String,
    val name: String,
    val encryptedEmbeddingsBlob: ByteArray,
    val embeddingCount: Int,
    val modelVersion: String,
    val isActive: Boolean = true,
    val createdAtUtcMs: Long,
    val spokenName: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EmployeeEntity) return false
        return id == other.id &&
            employeeCode == other.employeeCode &&
            name == other.name &&
            encryptedEmbeddingsBlob.contentEquals(other.encryptedEmbeddingsBlob) &&
            embeddingCount == other.embeddingCount &&
            modelVersion == other.modelVersion &&
            isActive == other.isActive &&
            spokenName == other.spokenName
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + encryptedEmbeddingsBlob.contentHashCode()
        return result
    }
}

@Entity(tableName = "outbox_punches")
data class OutboxPunchEntity(
    @PrimaryKey val logId: String,
    val employeeId: String,
    val employeeName: String,
    val punchType: String,
    val deviceTimestampUtcMs: Long,
    val elapsedRealtimeMs: Long,
    val confidence: Float,
    val syncStatus: String,
    val retryCount: Int = 0,
)

@Dao
interface EmployeeDao {
    @Query("SELECT * FROM employees WHERE isActive = 1 ORDER BY name ASC")
    suspend fun getActiveEmployees(): List<EmployeeEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(employee: EmployeeEntity)

    @Query("UPDATE employees SET isActive = 0 WHERE id = :employeeId")
    suspend fun softDelete(employeeId: String)
}

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun enqueue(punch: OutboxPunchEntity)

    @Query("SELECT * FROM outbox_punches WHERE syncStatus = 'PENDING' ORDER BY deviceTimestampUtcMs ASC LIMIT 50")
    suspend fun getPendingPunches(): List<OutboxPunchEntity>

    @Query("SELECT COUNT(*) FROM outbox_punches WHERE syncStatus = 'PENDING'")
    suspend fun getPendingCount(): Int

    @Query("UPDATE outbox_punches SET syncStatus = 'SYNCED' WHERE logId = :logId")
    suspend fun markSynced(logId: String)

    @Query("UPDATE outbox_punches SET retryCount = retryCount + 1 WHERE logId = :logId")
    suspend fun incrementRetry(logId: String)
}

@Database(
    entities = [EmployeeEntity::class, OutboxPunchEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class GlanceInDatabase : RoomDatabase() {
    abstract fun employeeDao(): EmployeeDao

    abstract fun outboxDao(): OutboxDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE employees ADD COLUMN spokenName TEXT")
            }
        }

        fun create(context: Context): GlanceInDatabase = Room.databaseBuilder(
            context.applicationContext,
            GlanceInDatabase::class.java,
            "glancein.db",
        ).addMigrations(MIGRATION_1_2).build()
    }
}
