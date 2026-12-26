package io.github.yehudashor.shulayim.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import io.github.yehudashor.shulayim.model.Clip
import io.github.yehudashor.shulayim.model.IntentKind
import io.github.yehudashor.shulayim.model.Notebook
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "notebooks")
internal data class NotebookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val colorIndex: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val archived: Boolean,
    val draftIntro: String,
    val lastExportedAt: Long,
    val sample: Boolean,
    val backupBytes: Long = 0,
)

@Entity(
    tableName = "clips",
    foreignKeys = [ForeignKey(
        entity = NotebookEntity::class,
        parentColumns = ["id"],
        childColumns = ["notebookId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("notebookId")],
)
internal data class ClipEntity(
    @PrimaryKey val id: String,
    val notebookId: String,
    val quote: String,
    val note: String,
    val kind: String,
    val sourceTitle: String,
    val sourceUrl: String,
    val createdAt: Long,
    val updatedAt: Long,
    val position: Int,
    val resolved: Boolean,
    val included: Boolean,
    val backupBytes: Long = 0,
)

internal data class NotebookWithClips(
    @Embedded val notebook: NotebookEntity,
    @Relation(parentColumn = "id", entityColumn = "notebookId")
    val clips: List<ClipEntity>,
)

@Dao
internal interface ShulayimDao {
    @Transaction
    @Query("SELECT * FROM notebooks ORDER BY archived ASC, updatedAt DESC, id ASC")
    fun observeLibrary(): Flow<List<NotebookWithClips>>

    @Query("SELECT * FROM notebooks ORDER BY archived ASC, updatedAt DESC, id ASC")
    suspend fun notebooks(): List<NotebookEntity>

    @Query("SELECT * FROM clips ORDER BY notebookId ASC, position ASC, createdAt ASC, id ASC")
    suspend fun clips(): List<ClipEntity>

    @Query("SELECT * FROM notebooks WHERE id = :id")
    suspend fun notebook(id: String): NotebookEntity?

    @Query("SELECT * FROM clips WHERE id = :id")
    suspend fun clip(id: String): ClipEntity?

    @Query("SELECT * FROM clips WHERE notebookId = :notebookId ORDER BY position ASC, createdAt ASC, id ASC")
    suspend fun clipsFor(notebookId: String): List<ClipEntity>

    @Query("SELECT COUNT(*) FROM notebooks")
    suspend fun notebookCount(): Int

    @Query("SELECT COUNT(*) FROM clips")
    suspend fun clipCount(): Int

    @Query("SELECT (SELECT COALESCE(SUM(backupBytes + 1), 0) FROM notebooks) + (SELECT COALESCE(SUM(backupBytes + 1), 0) FROM clips)")
    suspend fun backupPayloadBytes(): Long

    @Insert
    suspend fun insertNotebookRow(notebook: NotebookEntity)

    @Update
    suspend fun updateNotebookRow(notebook: NotebookEntity)

    @Insert
    suspend fun insertClipRow(clip: ClipEntity)

    @Update
    suspend fun updateClipRow(clip: ClipEntity)

    suspend fun insertNotebook(notebook: NotebookEntity) =
        insertNotebookRow(notebook.copy(backupBytes = BackupValidation.serializedSize(notebook.toModel())))

    suspend fun updateNotebook(notebook: NotebookEntity) =
        updateNotebookRow(notebook.copy(backupBytes = BackupValidation.serializedSize(notebook.toModel())))

    suspend fun insertClip(clip: ClipEntity) =
        insertClipRow(clip.copy(backupBytes = BackupValidation.serializedSize(clip.toModel())))

    suspend fun updateClip(clip: ClipEntity) =
        updateClipRow(clip.copy(backupBytes = BackupValidation.serializedSize(clip.toModel())))

    @Query("DELETE FROM clips WHERE id = :id")
    suspend fun deleteClip(id: String)
}

@Database(entities = [NotebookEntity::class, ClipEntity::class], version = 1, exportSchema = true)
internal abstract class ShulayimDatabase : RoomDatabase() {
    abstract fun dao(): ShulayimDao

    companion object {
        @Volatile private var instance: ShulayimDatabase? = null

        fun open(context: Context): ShulayimDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                ShulayimDatabase::class.java,
                "shulayim.db",
            ).build().also { instance = it }
        }
    }
}

internal fun Notebook.toEntity() = NotebookEntity(
    id, title, description, colorIndex, createdAt, updatedAt, archived,
    draftIntro, lastExportedAt, sample,
)

internal fun NotebookEntity.toModel() = Notebook(
    id, title, description, colorIndex, createdAt, updatedAt, archived,
    draftIntro, lastExportedAt, sample,
)

internal fun Clip.toEntity() = ClipEntity(
    id, notebookId, quote, note, kind.name, sourceTitle, sourceUrl,
    createdAt, updatedAt, position, resolved, included,
)

internal fun ClipEntity.toModel() = Clip(
    id, notebookId, quote, note, IntentKind.valueOf(kind), sourceTitle, sourceUrl,
    createdAt, updatedAt, position, resolved, included,
)
