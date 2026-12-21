package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Product::class,
        Customer::class,
        Sale::class,
        SaleItem::class,
        Supplier::class,
        PurchaseInvoice::class,
        User::class,
        HeldSale::class,
        HeldSaleItem::class,
        DeliveryNote::class,
        DeliveryNoteItem::class,
        Expense::class,
        Quote::class,
        QuoteItem::class,
        CasheaSettlement::class,
        PosTerminalRecord::class
    ],
    version = 31,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun productDao(): ProductDao
    abstract fun customerDao(): CustomerDao
    abstract fun saleDao(): SaleDao
    abstract fun supplierDao(): SupplierDao
    abstract fun purchaseInvoiceDao(): PurchaseInvoiceDao
    abstract fun userDao(): UserDao
    abstract fun heldSaleDao(): HeldSaleDao
    abstract fun deliveryNoteDao(): DeliveryNoteDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun quoteDao(): QuoteDao
    abstract fun casheaSettlementDao(): CasheaSettlementDao
    abstract fun posTerminalRecordDao(): PosTerminalRecordDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_23_24 = object : Migration(23, 24) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cashea_settlements` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `settlementDate` INTEGER NOT NULL,
                        `grossAmountUsd` REAL NOT NULL,
                        `commissionPercentage` REAL NOT NULL,
                        `commissionAmountUsd` REAL NOT NULL,
                        `netReceivedUsd` REAL NOT NULL,
                        `rateBcv` REAL NOT NULL,
                        `notes` TEXT NOT NULL,
                        `registeredBy` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_24_25 = object : Migration(24, 25) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `delivery_notes` ADD COLUMN `displayCurrency` TEXT NOT NULL DEFAULT 'USD'"
                )
            }
        }

        val MIGRATION_25_26 = object : Migration(25, 26) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pos_terminal_records` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `transactionDateTime` TEXT NOT NULL,
                        `transactionTimestamp` INTEGER NOT NULL,
                        `receiptNumber` TEXT NOT NULL,
                        `referenceNumber` TEXT NOT NULL,
                        `approvalNumber` TEXT NOT NULL,
                        `maskedCardNumber` TEXT NOT NULL,
                        `operationType` TEXT NOT NULL,
                        `totalAmount` REAL NOT NULL,
                        `currency` TEXT NOT NULL,
                        `transactionStatus` TEXT NOT NULL,
                        `bankOrTerminal` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `rawOcrText` TEXT NOT NULL,
                        `registeredBy` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private fun getColumnDefault(
            db: SupportSQLiteDatabase,
            tableName: String,
            columnName: String
        ): Pair<Boolean, String?> {
            db.query("PRAGMA table_info(`$tableName`)").use { cursor ->
                val nameIdx = cursor.getColumnIndex("name")
                val dfltIdx = cursor.getColumnIndex("dflt_value")
                while (cursor.moveToNext()) {
                    if (nameIdx >= 0 && cursor.getString(nameIdx).equals(columnName, ignoreCase = true)) {
                        val dflt = if (dfltIdx >= 0 && !cursor.isNull(dfltIdx)) cursor.getString(dfltIdx) else null
                        return true to dflt
                    }
                }
            }
            return false to null
        }

        val MIGRATION_26_27 = object : Migration(26, 27) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val (exists, _) = getColumnDefault(db, "users", "allowedModules")
                if (!exists) {
                    db.execSQL(
                        "ALTER TABLE `users` ADD COLUMN `allowedModules` TEXT NOT NULL DEFAULT ''"
                    )
                }
            }
        }

        val MIGRATION_27_28 = object : Migration(27, 28) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val (hasMinStock, _) = getColumnDefault(db, "products", "minStockAlertQuantity")
                if (!hasMinStock) {
                    db.execSQL(
                        "ALTER TABLE `products` ADD COLUMN `minStockAlertQuantity` REAL NOT NULL DEFAULT 5.0"
                    )
                }
                val (hasLowStockAlert, _) = getColumnDefault(db, "products", "isLowStockAlertEnabled")
                if (!hasLowStockAlert) {
                    db.execSQL(
                        "ALTER TABLE `products` ADD COLUMN `isLowStockAlertEnabled` INTEGER NOT NULL DEFAULT 1"
                    )
                }
            }
        }

        val MIGRATION_28_29 = object : Migration(28, 29) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val (exists, defaultVal) = getColumnDefault(db, "users", "isDeviceAuthorized")
                if (!exists) {
                    db.execSQL(
                        "ALTER TABLE `users` ADD COLUMN `isDeviceAuthorized` INTEGER NOT NULL DEFAULT 0"
                    )
                } else if (defaultVal != "0") {
                    // Column already exists from an earlier schema with DEFAULT 1; rebuild table so schema & defaultValue='0' match Room validation.
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `users_new` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `username` TEXT NOT NULL,
                            `pin` TEXT NOT NULL,
                            `role` TEXT NOT NULL,
                            `avatarUrl` TEXT NOT NULL,
                            `canEarnCommission` INTEGER NOT NULL,
                            `allowedModules` TEXT NOT NULL,
                            `isDeviceAuthorized` INTEGER NOT NULL DEFAULT 0
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        INSERT INTO `users_new` (`id`, `username`, `pin`, `role`, `avatarUrl`, `canEarnCommission`, `allowedModules`, `isDeviceAuthorized`)
                        SELECT `id`, `username`, `pin`, `role`, `avatarUrl`, `canEarnCommission`, `allowedModules`,
                        CASE WHEN UPPER(`role`) IN ('ADMIN', 'ADMINISTRADOR') THEN 1 ELSE 0 END
                        FROM `users`
                        """.trimIndent()
                    )
                    db.execSQL("DROP TABLE `users`")
                    db.execSQL("ALTER TABLE `users_new` RENAME TO `users`")
                }
            }
        }

        val MIGRATION_29_30 = object : Migration(29, 30) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val (hasCustEmail, _) = getColumnDefault(db, "customers", "email")
                if (!hasCustEmail) {
                    db.execSQL("ALTER TABLE `customers` ADD COLUMN `email` TEXT NOT NULL DEFAULT ''")
                }
                val (hasSaleEmail, _) = getColumnDefault(db, "sales", "customerEmail")
                if (!hasSaleEmail) {
                    db.execSQL("ALTER TABLE `sales` ADD COLUMN `customerEmail` TEXT NOT NULL DEFAULT ''")
                }
                val (hasFiscalStatus, _) = getColumnDefault(db, "sales", "fiscalStatus")
                if (!hasFiscalStatus) {
                    db.execSQL("ALTER TABLE `sales` ADD COLUMN `fiscalStatus` TEXT NOT NULL DEFAULT 'NO_APLICA'")
                }
                val (hasFiscalDocNumber, _) = getColumnDefault(db, "sales", "fiscalDocNumber")
                if (!hasFiscalDocNumber) {
                    db.execSQL("ALTER TABLE `sales` ADD COLUMN `fiscalDocNumber` TEXT NOT NULL DEFAULT ''")
                }
            }
        }

        val MIGRATION_30_31 = object : Migration(30, 31) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val (hasAssistantLevel, _) = getColumnDefault(db, "users", "assistantLevel")
                if (!hasAssistantLevel) {
                    db.execSQL("ALTER TABLE `users` ADD COLUMN `assistantLevel` TEXT NOT NULL DEFAULT 'NONE'")
                }
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "pos_database"
                )
                .addMigrations(
                    MIGRATION_23_24,
                    MIGRATION_24_25,
                    MIGRATION_25_26,
                    MIGRATION_26_27,
                    MIGRATION_27_28,
                    MIGRATION_28_29,
                    MIGRATION_29_30,
                    MIGRATION_30_31
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
