package com.nova.mobile.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [RecipeEntity::class, LutAssetEntity::class, SlotEntity::class], version = 1, exportSchema = false)
abstract class NovaDatabase : RoomDatabase() {
    abstract fun dao(): NovaDao

    companion object {
        @Volatile private var instance: NovaDatabase? = null
        fun get(context: Context): NovaDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, NovaDatabase::class.java, "nova-mobile.db")
                .fallbackToDestructiveMigration()
                .build()
                .also { instance = it }
        }
    }
}
