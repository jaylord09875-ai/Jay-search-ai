package com.searchai.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.searchai.app.data.local.converter.SearchAiTypeConverters
import com.searchai.app.data.local.dao.AnalysisHistoryDao
import com.searchai.app.data.local.dao.AnalysisResultDao
import com.searchai.app.data.local.dao.BatchReportDao
import com.searchai.app.data.local.dao.ImageMetadataDao
import com.searchai.app.data.local.dao.SavedReportDao
import com.searchai.app.data.local.entity.AnalysisHistoryEntity
import com.searchai.app.data.local.entity.AnalysisResultEntity
import com.searchai.app.data.local.entity.BatchReportEntity
import com.searchai.app.data.local.entity.ImageMetadataEntity
import com.searchai.app.data.local.entity.SavedReportEntity
import com.searchai.app.utils.AppConstants

/**
 * Room database for Search AI local offline persistence.
 *
 * Uses explicit non-destructive migrations — never drops or wipes user data on upgrade.
 */
@Database(
    entities = [
        ImageMetadataEntity::class,
        AnalysisHistoryEntity::class,
        AnalysisResultEntity::class,
        SavedReportEntity::class,
        BatchReportEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
@TypeConverters(SearchAiTypeConverters::class)
abstract class SearchAiDatabase : RoomDatabase() {
    abstract fun imageMetadataDao(): ImageMetadataDao
    abstract fun analysisHistoryDao(): AnalysisHistoryDao
    abstract fun analysisResultDao(): AnalysisResultDao
    abstract fun savedReportDao(): SavedReportDao
    abstract fun batchReportDao(): BatchReportDao

    companion object {
        /**
         * Safe non-destructive migration from v1 to v2 preserving all existing rows.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN title TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN image_uri TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN managed_image_path TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN image_name TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN image_width INTEGER")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN image_height INTEGER")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN image_size INTEGER")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN analysis_date INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN image_description TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN main_subject TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN complete_analysis_json TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN ocr_text TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN character_names_search TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN dialogue_text_search TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN character_count INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN dialogue_count INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN is_favourite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN image_content_hash TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE analysis_history ADD COLUMN content_fingerprint TEXT NOT NULL DEFAULT ''")

                // Backfill analysis_date for any pre-existing v1 rows from created_at_epoch_ms.
                db.execSQL("UPDATE analysis_history SET analysis_date = created_at_epoch_ms WHERE analysis_date = 0")

                db.execSQL("CREATE INDEX IF NOT EXISTS index_analysis_history_analysis_date ON analysis_history (analysis_date)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_analysis_history_is_favourite ON analysis_history (is_favourite)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_analysis_history_managed_image_path ON analysis_history (managed_image_path)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_analysis_history_content_fingerprint ON analysis_history (content_fingerprint)")
            }
        }

        /**
         * Safe non-destructive migration from v2 to v3 adding `batch_reports` table.
         * Leaves all existing individual history records untouched.
         */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `batch_reports` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `batch_id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `created_at_epoch_ms` INTEGER NOT NULL,
                        `total_images` INTEGER NOT NULL,
                        `completed_images` INTEGER NOT NULL,
                        `failed_images` INTEGER NOT NULL,
                        `cancelled_images` INTEGER NOT NULL,
                        `search_text` TEXT NOT NULL,
                        `combined_report_json` TEXT NOT NULL,
                        `thumbnail_paths_json` TEXT NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_batch_reports_batch_id ON batch_reports (batch_id)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_batch_reports_created_at_epoch_ms ON batch_reports (created_at_epoch_ms)")
            }
        }

        @Volatile
        private var instance: SearchAiDatabase? = null

        fun getInstance(context: Context): SearchAiDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SearchAiDatabase::class.java,
                    AppConstants.DATABASE_NAME,
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { created ->
                        instance = created
                    }
            }
        }
    }
}
