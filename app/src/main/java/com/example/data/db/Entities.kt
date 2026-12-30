package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val nameEn: String,
    val nameHi: String,
    val type: String, // "EXPENSE" or "INCOME"
    val iconKey: String,
    val colorHex: Long,
    val isDefault: Boolean = false,
    val sortOrder: Int = 100
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "personal_transactions",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index("categoryId"),
        Index("timestampMillis"),
        Index("type")
    ]
)
data class PersonalTransactionEntity(
    @PrimaryKey val id: String,
    val type: String, // "EXPENSE" or "INCOME"
    val amountPaise: Long,
    val categoryId: String,
    val paymentMethod: String, // "CASH", "UPI", "BANK_TRANSFER", "DEBIT_CARD", "CREDIT_CARD", "OTHER"
    val timestampMillis: Long,
    val description: String,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val merchantName: String = "",
    val billNumber: String = "",
    val taxPaise: Long = 0L,
    val ocrStatus: String = "NONE" // "NONE", "VERIFIED", "MANUAL"
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "udhaar_persons",
    indices = [Index("fullName"), Index("mobileNumber")]
)
data class UdhaarPersonEntity(
    @PrimaryKey val id: String,
    val fullName: String,
    val mobileNumber: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "udhaar_entries",
    foreignKeys = [
        ForeignKey(
            entity = UdhaarPersonEntity::class,
            parentColumns = ["id"],
            childColumns = ["personId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("personId"),
        Index("timestampMillis"),
        Index("entryType"),
        Index("expectedDueDateMillis")
    ]
)
data class UdhaarEntryEntity(
    @PrimaryKey val id: String,
    val personId: String,
    val entryType: String, // "GIVEN", "BORROWED", "RECEIVED_BACK", "REPAID"
    val amountPaise: Long,
    val timestampMillis: Long,
    val expectedDueDateMillis: Long? = null,
    val interestRatePercent: Double? = null,
    val paymentMethod: String = "CASH",
    val referenceNumber: String = "",
    val description: String = "",
    val notes: String = "",
    val parentEntryId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "bill_attachments",
    indices = [
        Index("transactionId"),
        Index("createdAt")
    ]
)
data class BillAttachmentEntity(
    @PrimaryKey val id: String,
    val transactionId: String,
    val transactionScope: String = "PERSONAL", // "PERSONAL" or "UDHAAR"
    val localFilePath: String,
    val originalFileName: String,
    val mimeType: String, // "image/jpeg", "image/png", "application/pdf"
    val fileSizeBytes: Long = 0L,
    val extractedText: String = "",
    val extractedMerchant: String = "",
    val extractedBillNumber: String = "",
    val extractedTaxPaise: Long = 0L,
    val ocrConfidence: String = "NONE", // "HIGH", "MEDIUM", "LOW", "NONE"
    val ocrStatus: String = "NONE", // "VERIFIED", "EDITED", "MANUAL", "NONE"
    val createdAt: Long = System.currentTimeMillis()
)
