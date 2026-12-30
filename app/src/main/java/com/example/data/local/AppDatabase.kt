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
        PosTerminalRecord::class,
        Order::class,
        OrderItem::class,
        PendingWrite::class,
        CloudIdMapping::class
    ],
    version = 43,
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
    abstract fun orderDao(): OrderDao
    abstract fun pendingWriteDao(): PendingWriteDao
    abstract fun cloudIdMappingDao(): CloudIdMappingDao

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

        val MIGRATION_31_32 = object : Migration(31, 32) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `orders` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `cloudId` TEXT NOT NULL,
                        `orderNumber` INTEGER NOT NULL,
                        `saleCloudId` TEXT NOT NULL,
                        `saleLocalId` INTEGER NOT NULL,
                        `customerName` TEXT NOT NULL,
                        `customerDocument` TEXT NOT NULL,
                        `tableLabel` TEXT NOT NULL,
                        `origin` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `paymentStatus` TEXT NOT NULL,
                        `linesCount` INTEGER NOT NULL,
                        `totalUsd` REAL NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        `createdByUsername` TEXT NOT NULL,
                        `createdByRole` TEXT NOT NULL,
                        `statusChangedAtMs` INTEGER NOT NULL,
                        `statusChangedBy` TEXT NOT NULL,
                        `deliveredAtMs` INTEGER NOT NULL,
                        `cancelledAtMs` INTEGER NOT NULL,
                        `cancelledBy` TEXT NOT NULL,
                        `cancelReason` TEXT NOT NULL,
                        `chargedAtMs` INTEGER NOT NULL,
                        `chargedBy` TEXT NOT NULL,
                        `stockShortageAtCharge` INTEGER NOT NULL,
                        `readyNotifiedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `order_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `cloudId` TEXT NOT NULL,
                        `orderLocalId` INTEGER NOT NULL,
                        `orderCloudId` TEXT NOT NULL,
                        `productCloudId` TEXT NOT NULL,
                        `productName` TEXT NOT NULL,
                        `quantity` REAL NOT NULL,
                        `priceUsd` REAL NOT NULL,
                        `taxExempt` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `position` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_32_33 = object : Migration(32, 33) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pending_writes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `tableName` TEXT NOT NULL,
                        `operation` TEXT NOT NULL,
                        `recordId` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `attempts` INTEGER NOT NULL,
                        `lastError` TEXT NOT NULL,
                        `nextAttemptAtMs` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_pending_writes_nextAttemptAtMs_createdAt` ON `pending_writes` (`nextAttemptAtMs`, `createdAt`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_pending_writes_tableName_recordId` ON `pending_writes` (`tableName`, `recordId`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cloud_id_mappings` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `entityType` TEXT NOT NULL,
                        `localId` INTEGER NOT NULL,
                        `cloudId` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_cloud_id_mappings_entityType_localId` ON `cloud_id_mappings` (`entityType`, `localId`)"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_cloud_id_mappings_entityType_cloudId` ON `cloud_id_mappings` (`entityType`, `cloudId`)"
                )
            }
        }

        val MIGRATION_33_34 = object : Migration(33, 34) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `fiscalControlNumber` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_34_35 = object : Migration(34, 35) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `fiscalErrorMessage` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_35_36 = object : Migration(35, 36) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `fiscalAssignedAt` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `fiscalControlRange` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `fiscalConsultUrl` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_36_37 = object : Migration(36, 37) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `divisasDiscountUsd` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `divisasDiscountPct` REAL NOT NULL DEFAULT 0")
            }
        }

        /**
         * Notas de credito y de debito emitidas contra una factura. Se guardan el numero y el
         * numero de control que devuelve la imprenta, para poder mostrarlas y no emitirlas dos veces.
         */
        /**
         * Datos del comprobante de retencion de IVA e ISLR que el cliente aplico sobre la factura.
         * Columnas nuevas con valor por defecto: no se toca nada existente.
         */
        /**
         * Codigo de barras separado del SKU. Columna nueva con valor por defecto: los productos
         * que ya existen conservan su codigo como SKU y quedan sin codigo de barras.
         */
        val MIGRATION_42_43 = object : Migration(42, 43) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `products` ADD COLUMN `barcode` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_41_42 = object : Migration(41, 42) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `retencionIvaComprobante` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `retencionIvaFecha` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `retencionIvaBase` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `retencionIvaTotal` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `retencionIvaRetenido` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `retencionIslrComprobante` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `retencionIslrFecha` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `retencionIslrRetenido` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `retencionIslrRifAgente` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `retencionIslrPorcentaje` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `retencionIslrCodigoOperacion` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_40_41 = object : Migration(40, 41) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `notaCreditoNumero` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `notaCreditoControl` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `notaDebitoNumero` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `notaDebitoControl` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_39_40 = object : Migration(39, 40) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sale_items` ADD COLUMN `garantiaValor` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sale_items` ADD COLUMN `garantiaUnidad` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sale_items` ADD COLUMN `garantiaVencimiento` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `held_sale_items` ADD COLUMN `garantiaValor` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `held_sale_items` ADD COLUMN `garantiaUnidad` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `paymentBiopagoBs` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `paymentCashBs` REAL NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `paymentDivisasElectronicasUsd` REAL NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_38_39 = object : Migration(38, 39) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `pagoMovilEstado` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `pagoMovilReferencia` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `pagoMovilMensaje` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_37_38 = object : Migration(37, 38) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `anulada` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `anuladaMotivo` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `anuladaAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `sales` ADD COLUMN `stockDeducido` TEXT NOT NULL DEFAULT ''")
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
                    MIGRATION_30_31,
                    MIGRATION_31_32,
                    MIGRATION_32_33,
                    MIGRATION_33_34,
                    MIGRATION_34_35,
                    MIGRATION_35_36,
                    MIGRATION_36_37,
                    MIGRATION_38_39,
                    MIGRATION_42_43,
                    MIGRATION_41_42,
                    MIGRATION_40_41,
                    MIGRATION_39_40,
                    MIGRATION_37_38
                )
                // Solo se permite el borrado para bases anteriores a la version 23, que no tienen
                // migraciones. Desde la 23 en adelante un cambio de esquema sin su Migration falla
                // en vez de borrarle los datos al cliente.
                .fallbackToDestructiveMigrationFrom(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22)
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
