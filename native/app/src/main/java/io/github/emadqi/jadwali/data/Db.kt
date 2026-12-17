package io.github.emadqi.jadwali.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * قاعدة البيانات (Room/SQLite) داخل الجوال.
 * item: كل عنصر في قائمة (مهمة، دواء، جرعة، قياس…) بنصه الكامل، وترتيبه داخل القائمة.
 *       المفتاح (kind, pos) مو id، عشان لو فيه عنصرين بنفس id في بيانات قديمة ما يضيع واحد منهم.
 * kv:   القيم المفردة (الإعدادات، «تم»، الجدول المعروض…).
 */
@Entity(tableName = "item", primaryKeys = ["kind", "pos"])
data class ItemRow(val kind: String, val pos: Int, val id: String?, val json: String)

@Entity(tableName = "kv")
data class KvRow(@PrimaryKey val key: String, val json: String)

@Dao
abstract class JadwaliDao {
    @Query("SELECT * FROM item ORDER BY kind, pos") abstract suspend fun items(): List<ItemRow>
    @Query("SELECT * FROM kv") abstract suspend fun kv(): List<KvRow>
    @Query("DELETE FROM item") abstract suspend fun clearItems()
    @Query("DELETE FROM kv") abstract suspend fun clearKv()
    @Insert abstract suspend fun insertItems(rows: List<ItemRow>)
    @Insert abstract suspend fun insertKv(rows: List<KvRow>)
    @Query("SELECT * FROM item WHERE kind = :kind ORDER BY pos") abstract suspend fun itemsOf(kind: String): List<ItemRow>
    @Query("DELETE FROM item WHERE kind = :kind") abstract suspend fun clearKind(kind: String)
    @Query("SELECT * FROM kv WHERE `key` = :key") abstract suspend fun kvOf(key: String): KvRow?
    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE) abstract suspend fun upsertKv(rows: List<KvRow>)

    /** يكتب الأجزاء اللي تغيّرت بس (قائمة كاملة لكل نوع تغيّر)، مرة وحدة */
    @Transaction
    open suspend fun writeParts(items: Map<String, List<ItemRow>>, kv: List<KvRow>) {
        for ((kind, rows) in items) { clearKind(kind); insertItems(rows) }
        if (kv.isNotEmpty()) upsertKv(kv)
    }

    /** يستبدل كل البيانات مرة وحدة: لو فشل أي جزء ما يتغيّر شي */
    @Transaction
    open suspend fun replaceAll(items: List<ItemRow>, kv: List<KvRow>) {
        clearItems(); clearKv(); insertItems(items); insertKv(kv)
    }
}

@Database(entities = [ItemRow::class, KvRow::class], version = 1, exportSchema = true)
abstract class JadwaliDb : RoomDatabase() {
    abstract fun dao(): JadwaliDao

    companion object {
        const val NAME = "jadwali.db"
        fun open(ctx: Context, name: String = NAME): JadwaliDb =
            Room.databaseBuilder(ctx.applicationContext, JadwaliDb::class.java, name)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .addCallback(object : Callback() {
                    // كل حفظ يوصل للقرص قبل ما نقول «انحفظ» (حتى لو انقطعت البطارية)
                    override fun onOpen(db: SupportSQLiteDatabase) {
                        db.query("PRAGMA synchronous = FULL").close()
                    }
                })
                .build()
    }
}
