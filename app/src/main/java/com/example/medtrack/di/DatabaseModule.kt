package com.example.medtrack.di

import android.content.Context
import androidx.room.Room
import com.example.medtrack.repository.local.DatabaseMigrations
import com.example.medtrack.repository.local.IntegrationMigrations
import com.example.medtrack.repository.local.MedTrackDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideMedTrackDatabase(
        @ApplicationContext context: Context
    ): MedTrackDatabase {
        return Room.databaseBuilder(
            context,
            MedTrackDatabase::class.java,
            "medtrack.db"
        )
            .addMigrations(
                DatabaseMigrations.MIGRATION_1_2,
                DatabaseMigrations.MIGRATION_2_3,
                DatabaseMigrations.MIGRATION_3_4,
                IntegrationMigrations.FROM_4
            )
            .build()
    }
}