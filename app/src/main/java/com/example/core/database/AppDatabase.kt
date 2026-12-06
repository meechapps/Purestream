package com.example.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PlaylistEntity::class,
        ChannelEntity::class,
        GuideChannelEntity::class,
        ProgrammeEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun channelDao(): ChannelDao
    abstract fun guideDao(): GuideDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE channels ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE channels ADD COLUMN lastWatchedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_channels_isFavorite ON channels(isFavorite)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_channels_lastWatchedAt ON channels(lastWatchedAt)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN autoEpgUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE playlists ADD COLUMN customEpgUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE playlists ADD COLUMN epgLastUpdatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN epgProgramCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN epgLastError TEXT")

                db.execSQL("ALTER TABLE channels ADD COLUMN manualGuideChannelId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE channels ADD COLUMN matchedGuidePlaylistId INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE channels ADD COLUMN matchedGuideChannelId TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_channels_tvgId ON channels(tvgId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_channels_matchedGuideChannelId ON channels(matchedGuideChannelId)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS epg_channels (
                        playlistId INTEGER NOT NULL,
                        xmltvId TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        normalizedName TEXT NOT NULL,
                        iconUrl TEXT NOT NULL DEFAULT '',
                        PRIMARY KEY(playlistId, xmltvId),
                        FOREIGN KEY(playlistId) REFERENCES playlists(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_epg_channels_playlistId ON epg_channels(playlistId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_epg_channels_xmltvId ON epg_channels(xmltvId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_epg_channels_normalizedName ON epg_channels(normalizedName)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_epg_channels_displayName ON epg_channels(displayName)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS epg_programmes (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        playlistId INTEGER NOT NULL,
                        channelXmltvId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        description TEXT NOT NULL DEFAULT '',
                        category TEXT NOT NULL DEFAULT '',
                        startTimeMs INTEGER NOT NULL,
                        endTimeMs INTEGER NOT NULL,
                        FOREIGN KEY(playlistId) REFERENCES playlists(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_epg_programmes_playlistId_channelXmltvId_startTimeMs_endTimeMs ON epg_programmes(playlistId, channelXmltvId, startTimeMs, endTimeMs)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_epg_programmes_startTimeMs_endTimeMs ON epg_programmes(startTimeMs, endTimeMs)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_epg_programmes_title ON epg_programmes(title)",
                )
            }
        }

        fun create(context: Context): AppDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "purestream.db",
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
        }
    }
}
