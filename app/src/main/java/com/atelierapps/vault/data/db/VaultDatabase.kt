package com.atelierapps.vault.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.atelierapps.vault.data.entity.AlbumEntity
import com.atelierapps.vault.data.entity.AlbumSkipEntity
import com.atelierapps.vault.data.entity.AutoTagRuleEntity
import com.atelierapps.vault.data.entity.MediaItemEntity
import com.atelierapps.vault.data.entity.MediaTagCrossRef
import com.atelierapps.vault.data.entity.SavedViewEntity
import com.atelierapps.vault.data.entity.TagEntity
import com.atelierapps.vault.crypto.DbKeyStore
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import android.util.Log

/**
 * Metadata store (spec §2). Media blobs and thumbnails are NOT here — only rows.
 *
 * Encrypted with SQLCipher, closing the plaintext-metadata gap that §2.1
 * documented as a known v1 trade-off: filenames, tag names, album names and
 * dates used to sit readable next to the encrypted media they describe. See
 * [DbCipher] for the one-time migration and [com.atelierapps.vault.crypto.DbKeyStore]
 * for why the database key, unlike the media key, is not gated on biometrics.
 */
@Database(
    entities = [
        MediaItemEntity::class, TagEntity::class, MediaTagCrossRef::class,
        AutoTagRuleEntity::class, AlbumEntity::class, SavedViewEntity::class,
        AlbumSkipEntity::class,
    ],
    version = 13,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun tagDao(): TagDao
    abstract fun albumDao(): AlbumDao
    abstract fun savedViewDao(): SavedViewDao

    companion object {
        private const val TAG = "VaultDatabase"

        @Volatile private var instance: VaultDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
            }
        }

        // Recycle bin: nullable soft-delete timestamp + supporting index.
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN deletedAtMillis INTEGER")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_media_deletedAtMillis ON media(deletedAtMillis)")
            }
        }

        // Auto-tag rules table (feature since retired; table kept, see
        // AutoTagRuleEntity). Column defs must match what Room generates for
        // AutoTagRuleEntity (types, NOT NULL, DEFAULT 1 on enabled, PK on id).
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `auto_tag_rule` (" +
                        "`id` TEXT NOT NULL, " +
                        "`matchKind` TEXT NOT NULL, " +
                        "`matchValue` TEXT NOT NULL, " +
                        "`tagNames` TEXT NOT NULL, " +
                        "`enabled` INTEGER NOT NULL DEFAULT 1, " +
                        "`createdAtMillis` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
            }
        }

        // Albums. The media.albumId column already exists from v1, so only the
        // album table is new. Column defs must match AlbumEntity.
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `album` (" +
                        "`id` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`createdAtMillis` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
            }
        }

        // Albums gain an explicitly chosen cover (nullable, no DB default).
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE album ADD COLUMN coverId TEXT")
            }
        }

        // Resume positions, which only became storable once the database was
        // encrypted.
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN resumePositionMillis INTEGER")
            }
        }

        // Per-video display rotation, for files that were encoded sideways.
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN videoRotationDegrees INTEGER")
            }
        }

        // Notes and view history. Additive only: three new columns, nothing
        // existing rewritten. viewCount's DEFAULT 0 must match the entity's
        // @ColumnInfo(defaultValue = "0") or Room's schema check fails on open.
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN note TEXT")
                db.execSQL("ALTER TABLE media ADD COLUMN lastViewedAtMillis INTEGER")
                db.execSQL("ALTER TABLE media ADD COLUMN viewCount INTEGER NOT NULL DEFAULT 0")
            }
        }

        // Saved views. Additive only: one new table, nothing existing touched.
        // Column defs must match SavedViewEntity.
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `saved_view` (" +
                        "`id` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`spec` TEXT NOT NULL, " +
                        "`createdAtMillis` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
            }
        }

        // Bookmarks and the watch-later queue. Additive only: two nullable
        // columns on media, nothing existing rewritten.
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE media ADD COLUMN bookmarks TEXT")
                db.execSQL("ALTER TABLE media ADD COLUMN watchLaterAtMillis INTEGER")
            }
        }

        // Albums that follow tags. Additive only: a nullable column on album
        // and a new table; nothing existing rewritten. Column defs must match
        // AlbumEntity and AlbumSkipEntity.
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE album ADD COLUMN tagRule TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `album_skip` (" +
                        "`albumId` TEXT NOT NULL, " +
                        "`mediaId` TEXT NOT NULL, " +
                        "PRIMARY KEY(`albumId`, `mediaId`))",
                )
            }
        }

        // People tags. Additive only: one flag column on tags. DEFAULT 0 must
        // match TagEntity's @ColumnInfo(defaultValue = "0").
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tags ADD COLUMN isPerson INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun get(context: Context): VaultDatabase =
            instance ?: synchronized(this) {
                instance ?: build(context.applicationContext).also { instance = it }
            }

        private fun build(app: Context): VaultDatabase {
            // Migrates a plaintext database if there is one. Returns false only
            // when that failed, in which case the file is still plaintext and
            // must be opened without the cipher.
            val encrypted = DbCipher.ensureEncrypted(app)
            // Try the mode we believe the file is in, then the other one. Room
            // opens lazily, so getting this wrong doesn't fail here — it fails
            // later at whatever screen happens to query first, as a crash with
            // no obvious connection to the database. Being wrong is survivable;
            // being wrong silently is not.
            return open(app, cipher = encrypted)
                ?: open(app, cipher = !encrypted)
                ?: error("vault.db could not be opened encrypted or plaintext")
        }

        private fun open(app: Context, cipher: Boolean): VaultDatabase? {
            val builder = Room.databaseBuilder(app, VaultDatabase::class.java, "vault.db")
                .addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4,
                    MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
                    MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12,
                    MIGRATION_12_13,
                )
            if (cipher) {
                builder.openHelperFactory(SupportOpenHelperFactory(DbKeyStore.passphraseBytes(app)))
            }
            val db = builder.build()
            // Force the open now rather than at the first query, so a bad guess
            // is caught here where there is still a second option.
            return runCatching { db.openHelper.readableDatabase.version; db }
                .getOrElse {
                    Log.e(TAG, "open failed with cipher=" + cipher, it)
                    runCatching { db.close() }
                    null
                }
        }
    }
}
