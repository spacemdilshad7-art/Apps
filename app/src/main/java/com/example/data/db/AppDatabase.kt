package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CategoryEntity::class,
        PersonalTransactionEntity::class,
        UdhaarPersonEntity::class,
        UdhaarEntryEntity::class,
        BillAttachmentEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun personalTransactionDao(): PersonalTransactionDao
    abstract fun udhaarPersonDao(): UdhaarPersonDao
    abstract fun udhaarEntryDao(): UdhaarEntryDao
    abstract fun billAttachmentDao(): BillAttachmentDao

    companion object {
        const val DB_NAME = "expense_manager.db"

        /**
         * Non-destructive migration 1 -> 2 adding OCR fields to personal_transactions
         * and introducing the bill_attachments table.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE personal_transactions ADD COLUMN merchantName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE personal_transactions ADD COLUMN billNumber TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE personal_transactions ADD COLUMN taxPaise INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE personal_transactions ADD COLUMN ocrStatus TEXT NOT NULL DEFAULT 'NONE'")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `bill_attachments` (
                        `id` TEXT NOT NULL,
                        `transactionId` TEXT NOT NULL,
                        `transactionScope` TEXT NOT NULL,
                        `localFilePath` TEXT NOT NULL,
                        `originalFileName` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `fileSizeBytes` INTEGER NOT NULL,
                        `extractedText` TEXT NOT NULL,
                        `extractedMerchant` TEXT NOT NULL,
                        `extractedBillNumber` TEXT NOT NULL,
                        `extractedTaxPaise` INTEGER NOT NULL,
                        `ocrConfidence` TEXT NOT NULL,
                        `ocrStatus` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bill_attachments_transactionId` ON `bill_attachments` (`transactionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bill_attachments_createdAt` ON `bill_attachments` (`createdAt`)")
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DB_NAME
                )
                    .addMigrations(*ALL_MIGRATIONS)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            DefaultCategories.all.forEach { cat ->
                                db.execSQL(
                                    """
                                    INSERT OR IGNORE INTO categories (id, nameEn, nameHi, type, iconKey, colorHex, isDefault, sortOrder)
                                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                                    """.trimIndent(),
                                    arrayOf<Any>(
                                        cat.id,
                                        cat.nameEn,
                                        cat.nameHi,
                                        cat.type,
                                        cat.iconKey,
                                        cat.colorHex,
                                        if (cat.isDefault) 1 else 0,
                                        cat.sortOrder
                                    )
                                )
                            }
                        }
                    })
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
