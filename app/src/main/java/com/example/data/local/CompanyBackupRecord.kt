package com.example.data.local

import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class AccountFullBackup(
    val googleAccount: String = "",
    val storeName: String = "",
    val storeRif: String = "",
    val storePhone: String = "",
    val storeAddress: String = "",
    val companyRegisteredAt: Long = 0L,
    val isCompanyRegistered: Boolean = false,
    val lastBackupTimestamp: Long = System.currentTimeMillis(),
    val isLicensed: Boolean = false,
    val licenseKey: String = "",
    val licenseAdminUser: String = "",
    val licenseGoogleAccount: String = "",
    val licenseActivatedAt: Long = 0L,
    val isUnlimitedInventory: Boolean = true,
    val customProductLimit: Int = 50,
    val isUnlimitedDailyInvoices: Boolean = true,
    val customDailyInvoiceLimit: Int = 30,
    val isFullTimeLicense: Boolean = false,
    val hasUsedTrialCode12345678: Boolean = false,
    val licenseExpiryTimestamp: Long = 0L,
    val licenseStatus: String = "LIMITED",
    val products: List<Product> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val sales: List<Sale> = emptyList(),
    val saleItems: List<SaleItem> = emptyList(),
    val purchaseInvoices: List<PurchaseInvoice> = emptyList(),
    val suppliers: List<Supplier> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val users: List<User> = emptyList(),
    val posTerminalRecords: List<PosTerminalRecord> = emptyList()
)

@Serializable
@JsonClass(generateAdapter = true)
data class CompanyBackupRecord(
    val googleAccount: String = "",
    val storeName: String = "",
    val storeRif: String = "",
    val backupJson: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)
