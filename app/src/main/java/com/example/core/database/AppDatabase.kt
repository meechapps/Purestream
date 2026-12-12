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
        AddonEntity::class,
        VodLibraryEntity::class,
        ProviderVodCategoryEntity::class,
        ProviderVodItemEntity::class,
        PlaylistGroupOverrideEntity::class,
    ],
    version = 10,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun channelDao(): ChannelDao
    abstract fun guideDao(): GuideDao
    abstract fun addonDao(): AddonDao
    abstract fun vodLibraryDao(): VodLibraryDao
    abstract fun providerVodDao(): ProviderVodDao
    abstract fun groupOverrideDao(): GroupOverrideDao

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

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS stremio_addons (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        manifestUrl TEXT NOT NULL,
                        domain TEXT NOT NULL,
                        manifestId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        version TEXT NOT NULL,
                        description TEXT NOT NULL DEFAULT '',
                        manifestJson TEXT NOT NULL,
                        isEnabled INTEGER NOT NULL DEFAULT 1,
                        sortOrder INTEGER NOT NULL DEFAULT 0,
                        addedAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_stremio_addons_manifestUrl ON stremio_addons(manifestUrl)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_stremio_addons_sortOrder ON stremio_addons(sortOrder)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS vod_library (
                        metaKey TEXT PRIMARY KEY NOT NULL,
                        metaId TEXT NOT NULL,
                        type TEXT NOT NULL,
                        name TEXT NOT NULL,
                        posterUrl TEXT NOT NULL DEFAULT '',
                        year TEXT NOT NULL DEFAULT '',
                        inMyList INTEGER NOT NULL DEFAULT 0,
                        myListAddedAt INTEGER NOT NULL DEFAULT 0,
                        lastEpisodeId TEXT NOT NULL DEFAULT '',
                        lastEpisodeTitle TEXT NOT NULL DEFAULT '',
                        lastSeason INTEGER,
                        lastEpisodeNumber INTEGER,
                        lastStreamName TEXT NOT NULL DEFAULT '',
                        positionMs INTEGER NOT NULL DEFAULT 0,
                        durationMs INTEGER NOT NULL DEFAULT 0,
                        lastWatchedAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_vod_library_inMyList_myListAddedAt ON vod_library(inMyList, myListAddedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_vod_library_lastWatchedAt ON vod_library(lastWatchedAt)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playlists ADD COLUMN vodLastUpdatedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN vodMovieCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN vodSeriesCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playlists ADD COLUMN vodLastError TEXT")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS provider_vod_categories (
                        playlistId INTEGER NOT NULL,
                        mediaType TEXT NOT NULL,
                        categoryId TEXT NOT NULL,
                        categoryName TEXT NOT NULL,
                        sortOrder INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(playlistId, mediaType, categoryId),
                        FOREIGN KEY(playlistId) REFERENCES playlists(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_provider_vod_categories_playlistId_mediaType_sortOrder ON provider_vod_categories(playlistId, mediaType, sortOrder)",
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS provider_vod_items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        playlistId INTEGER NOT NULL,
                        mediaType TEXT NOT NULL,
                        remoteId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        normalizedTitle TEXT NOT NULL,
                        year TEXT NOT NULL DEFAULT '',
                        posterUrl TEXT NOT NULL DEFAULT '',
                        backdropUrl TEXT NOT NULL DEFAULT '',
                        categoryId TEXT NOT NULL DEFAULT '',
                        categoryName TEXT NOT NULL DEFAULT 'Uncategorized',
                        containerExtension TEXT NOT NULL DEFAULT '',
                        rating TEXT NOT NULL DEFAULT '',
                        plot TEXT NOT NULL DEFAULT '',
                        cast TEXT NOT NULL DEFAULT '',
                        genres TEXT NOT NULL DEFAULT '',
                        imdbId TEXT NOT NULL DEFAULT '',
                        tmdbId TEXT NOT NULL DEFAULT '',
                        sortOrder INTEGER NOT NULL DEFAULT 0,
                        addedAt INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY(playlistId) REFERENCES playlists(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_provider_vod_items_playlistId_mediaType_remoteId ON provider_vod_items(playlistId, mediaType, remoteId)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_provider_vod_items_mediaType_categoryName_sortOrder ON provider_vod_items(mediaType, categoryName, sortOrder)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_provider_vod_items_playlistId_mediaType_sortOrder ON provider_vod_items(playlistId, mediaType, sortOrder)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_provider_vod_items_normalizedTitle_year ON provider_vod_items(normalizedTitle, year)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_provider_vod_items_imdbId ON provider_vod_items(imdbId)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_provider_vod_items_tmdbId ON provider_vod_items(tmdbId)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_provider_vod_items_title ON provider_vod_items(title)",
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE channels ADD COLUMN isHidden INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_channels_isHidden ON channels(isHidden)")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE channels ADD COLUMN originalGroupTitle TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE channels ADD COLUMN isGroupHidden INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE channels SET originalGroupTitle = groupTitle WHERE originalGroupTitle = ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_channels_originalGroupTitle ON channels(originalGroupTitle)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_channels_isGroupHidden ON channels(isGroupHidden)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS playlist_group_overrides (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        playlistId INTEGER NOT NULL,
                        originalGroupName TEXT NOT NULL,
                        customName TEXT NOT NULL DEFAULT '',
                        isEnabled INTEGER NOT NULL DEFAULT 1,
                        sortOrder INTEGER NOT NULL DEFAULT 0,
                        isNew INTEGER NOT NULL DEFAULT 0,
                        FOREIGN KEY(playlistId) REFERENCES playlists(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_playlist_group_overrides_playlistId_originalGroupName ON playlist_group_overrides(playlistId, originalGroupName)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_playlist_group_overrides_playlistId_sortOrder ON playlist_group_overrides(playlistId, sortOrder)",
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO playlist_group_overrides (playlistId, originalGroupName, customName, isEnabled, sortOrder, isNew)
                    SELECT playlistId, groupTitle, '', 1, 0, 0
                    FROM channels
                    WHERE groupTitle != ''
                    GROUP BY playlistId, groupTitle
                    """.trimIndent(),
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vod_library ADD COLUMN torrentInfoHash TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vod_library ADD COLUMN torrentFileIdx INTEGER")
                db.execSQL("ALTER TABLE vod_library ADD COLUMN torrentSources TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vod_library ADD COLUMN torrentFilename TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_vod_library_torrentInfoHash_torrentFileIdx ON vod_library(torrentInfoHash, torrentFileIdx)",
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vod_library ADD COLUMN isCompleted INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vod_library ADD COLUMN sourceAddonId INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE vod_library ADD COLUMN sourceAddonManifestId TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vod_library ADD COLUMN sourceAddonName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vod_library ADD COLUMN streamKey TEXT NOT NULL DEFAULT ''")
            }
        }

        fun create(context: Context): AppDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "purestream.db",
            )
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                )
                .build()
        }
    }
}
