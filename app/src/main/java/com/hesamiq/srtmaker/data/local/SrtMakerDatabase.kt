package com.hesamiq.srtmaker.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities =
    [
      ProjectEntity::class,
      AudioChunkEntity::class,
      SubtitleCueEntity::class,
      TranslationTrackEntity::class,
      TranslationBatchEntity::class,
    ],
  version = 1,
  exportSchema = false,
)
abstract class SrtMakerDatabase : RoomDatabase() {
  abstract fun projectDao(): ProjectDao
  abstract fun audioChunkDao(): AudioChunkDao
  abstract fun subtitleCueDao(): SubtitleCueDao
  abstract fun translationDao(): TranslationDao

  companion object {
    @Volatile private var instance: SrtMakerDatabase? = null

    fun getInstance(context: Context): SrtMakerDatabase =
      instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                SrtMakerDatabase::class.java,
                "srt_maker.db",
              )
              .build()
              .also { instance = it }
        }
  }
}
