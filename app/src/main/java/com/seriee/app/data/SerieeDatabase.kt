package com.seriee.app.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert

/**
 * Library storage (issue #92).
 *
 * Each title is its own row instead of one JSON array string in
 * SharedPreferences, so an edit rewrites one row instead of re-serializing the
 * whole collection, and the indexed projection columns let widgets/Insights
 * ask "what is pinned / watching / recent?" without parsing every item.
 *
 * The full item is kept in [MediaItemRow.payload] as the same JSON the backup
 * format uses. Round-tripping therefore stays byte-compatible with existing
 * exports and with libraries written before the migration, while the nested
 * shapes (seasons, episode maps) do not need a dozen extra tables.
 */
@Entity(
    tableName = "media_items",
    indices = [
        Index("status"),
        Index("type"),
        Index("pinned"),
        Index("updated_at"),
    ]
)
data class MediaItemRow(
    @PrimaryKey val id: String,
    val title: String,
    val type: String,
    val status: String,
    val pinned: Boolean,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    /** Position in the library list, so the pre-Room ordering survives. */
    val position: Int,
    /** Full [MediaItem] JSON, written with the same encoder as backups. */
    val payload: String,
)

/**
 * Projection of [MediaItemRow] without the payload: listing titles, statuses
 * or pins never needs to load (let alone parse) every item's full JSON.
 */
data class MediaItemSummary(
    val id: String,
    val title: String,
    val type: String,
    val status: String,
    val pinned: Boolean,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    val position: Int,
)

/** One watch event per row; the key matches [WatchHistoryRules]' de-duplication. */
@Entity(
    tableName = "watch_history",
    primaryKeys = ["item_id", "season", "episode", "watched_at"],
    indices = [Index("watched_at")]
)
data class WatchEventRow(
    @ColumnInfo(name = "item_id") val itemId: String,
    val title: String,
    val type: String,
    val season: Int,
    val episode: Int,
    val count: Int,
    @ColumnInfo(name = "watched_at") val watchedAt: Long,
)

@Dao
interface SerieeDao {

    @Query("SELECT * FROM media_items ORDER BY position ASC, id ASC")
    fun items(): List<MediaItemRow>

    @Query("SELECT id FROM media_items")
    fun itemIds(): List<String>

    /** One row by id, so a single-title lookup never loads the whole library. */
    @Query("SELECT * FROM media_items WHERE id = :id")
    fun item(id: String): MediaItemRow?

    /** Payload-free listing, in library order. */
    @Query(
        "SELECT id, title, type, status, pinned, updated_at, position " +
            "FROM media_items ORDER BY position ASC, id ASC"
    )
    fun itemSummaries(): List<MediaItemSummary>

    /** Emptiness/size checks must not drag every payload string into memory. */
    @Query("SELECT COUNT(*) FROM media_items")
    fun itemCount(): Int

    @Query("SELECT COUNT(*) FROM watch_history")
    fun historyCount(): Int

    @Upsert
    fun upsertItems(rows: List<MediaItemRow>)

    /**
     * Reorder-only write: touches the position column and nothing else, so
     * shifting a title does not re-serialize (or rewrite) its payload — nor
     * the payloads of every title below it whose position moved with it.
     */
    @Query("UPDATE media_items SET position = :position WHERE id = :id")
    fun updateItemPosition(id: String, position: Int)

    /** Batched CASE position update (a11y M4): one statement per chunk. */
    @RawQuery
    fun updateItemPositions(query: SupportSQLiteQuery): Int

    /**
     * One DELETE with one bound variable per id: callers must chunk large
     * id lists (the repository uses 500) to stay under SQLite's
     * bound-variable limit on older builds (issue #275).
     */
    @Query("DELETE FROM media_items WHERE id IN (:ids)")
    fun deleteItems(ids: List<String>)

    @Query("DELETE FROM media_items")
    fun clearItems()

    @Query("SELECT * FROM watch_history ORDER BY watched_at DESC")
    fun history(): List<WatchEventRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertHistory(rows: List<WatchEventRow>)

    @Query("DELETE FROM watch_history")
    fun clearHistory()

    @Transaction
    fun replaceAllItems(rows: List<MediaItemRow>) {
        clearItems()
        upsertItems(rows)
    }

    @Transaction
    fun replaceAllHistory(rows: List<WatchEventRow>) {
        clearHistory()
        insertHistory(rows)
    }
}

@Database(
    entities = [MediaItemRow::class, WatchEventRow::class],
    version = 1,
    exportSchema = false
)
abstract class SerieeDatabase : RoomDatabase() {

    abstract fun dao(): SerieeDao

    companion object {
        /**
         * One connection per database file. The path is the key so tests stay
         * isolated: Robolectric builds a fresh data directory (and therefore a
         * fresh path) per test, while a real app always resolves the same file.
         */
        private val instances = java.util.concurrent.ConcurrentHashMap<String, SerieeDatabase>()

        fun get(context: Context): SerieeDatabase {
            val app = context.applicationContext
            val path = app.getDatabasePath("seriee.db").absolutePath
            instances[path]?.let { if (it.isOpen) return it }
            return synchronized(instances) {
                instances[path]?.let { if (it.isOpen) return it }
                val db = Room.databaseBuilder(app, SerieeDatabase::class.java, "seriee.db")
                    // The repository API is synchronous by design (widgets and
                    // the ViewModel read it from the main thread), exactly like
                    // the SharedPreferences reads it replaces. Every write still
                    // runs on the writer thread or inside saveItems' lock.
                    .allowMainThreadQueries()
                    .build()
                instances[path] = db
                db
            }
        }
    }
}
