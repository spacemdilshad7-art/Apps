package com.example.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.example.data.db.AppDatabase
import com.example.data.db.BillAttachmentEntity
import com.example.data.db.CategoryEntity
import com.example.data.db.DefaultCategories
import com.example.data.db.PersonalTransactionEntity
import com.example.data.db.UdhaarEntryEntity
import com.example.data.db.UdhaarPersonEntity
import com.example.data.model.BackupPayload
import com.example.ocr.AttachmentStorage
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class ExpenseRepository(private val database: AppDatabase) {
    private val categoryDao = database.categoryDao()
    private val personalDao = database.personalTransactionDao()
    private val personDao = database.udhaarPersonDao()
    private val udhaarEntryDao = database.udhaarEntryDao()
    private val attachmentDao = database.billAttachmentDao()

    val categories: Flow<List<CategoryEntity>> = categoryDao.observeAll()
    val personalTransactions: Flow<List<PersonalTransactionEntity>> = personalDao.observeAll()
    val udhaarPersons: Flow<List<UdhaarPersonEntity>> = personDao.observeAll()
    val udhaarEntries: Flow<List<UdhaarEntryEntity>> = udhaarEntryDao.observeAll()
    val billAttachments: Flow<List<BillAttachmentEntity>> = attachmentDao.observeAll()

    suspend fun ensureDefaultCategories() {
        if (categoryDao.count() == 0) {
            categoryDao.insertAll(DefaultCategories.all)
        }
    }

    // Categories
    suspend fun saveCategory(
        id: String?,
        nameEn: String,
        nameHi: String,
        type: String,
        iconKey: String,
        colorHex: Long
    ) {
        val catId = id ?: "custom_${UUID.randomUUID()}"
        val entity = CategoryEntity(
            id = catId,
            nameEn = nameEn.trim(),
            nameHi = nameHi.trim().ifBlank { nameEn.trim() },
            type = type,
            iconKey = iconKey,
            colorHex = colorHex,
            isDefault = false,
            sortOrder = 200
        )
        categoryDao.upsert(entity)
    }

    suspend fun deleteCategoryIfUnused(categoryId: String): Boolean {
        val usedCount = categoryDao.transactionCountForCategory(categoryId)
        if (usedCount > 0) return false
        categoryDao.deleteById(categoryId)
        return true
    }

    // Personal Transactions + Linked Bill Attachments
    suspend fun savePersonalTransactionWithAttachments(
        transaction: PersonalTransactionEntity,
        newAttachments: List<BillAttachmentEntity>,
        removedAttachmentIds: List<String>
    ) {
        database.withTransaction {
            personalDao.upsert(transaction.copy(updatedAt = System.currentTimeMillis()))
            removedAttachmentIds.forEach { attachmentDao.deleteById(it) }
            if (newAttachments.isNotEmpty()) {
                val linked = newAttachments.map { it.copy(transactionId = transaction.id, transactionScope = "PERSONAL") }
                attachmentDao.insertAll(linked)
            }
        }
    }

    suspend fun savePersonalTransaction(transaction: PersonalTransactionEntity) {
        personalDao.upsert(transaction.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deletePersonalTransaction(id: String) {
        val attachments = attachmentDao.getForTransaction(id)
        database.withTransaction {
            attachmentDao.deleteForTransaction(id)
            personalDao.deleteById(id)
        }
        attachments.forEach { AttachmentStorage.deleteFileQuietly(it.localFilePath) }
    }

    // Bill Attachments
    suspend fun saveAttachment(attachment: BillAttachmentEntity) {
        attachmentDao.upsert(attachment)
    }

    suspend fun deleteAttachment(attachment: BillAttachmentEntity) {
        attachmentDao.deleteById(attachment.id)
        AttachmentStorage.deleteFileQuietly(attachment.localFilePath)
    }

    suspend fun getAttachmentsForTransaction(transactionId: String): List<BillAttachmentEntity> =
        attachmentDao.getForTransaction(transactionId)

    // Udhaar Persons & Entries
    suspend fun findOrCreatePerson(fullName: String, mobileNumber: String, notes: String = ""): UdhaarPersonEntity {
        val trimmed = fullName.trim()
        val existing = personDao.findByExactName(trimmed)
        if (existing != null) {
            if (mobileNumber.isNotBlank() && existing.mobileNumber.isBlank()) {
                val updated = existing.copy(
                    mobileNumber = mobileNumber.trim(),
                    updatedAt = System.currentTimeMillis()
                )
                personDao.update(updated)
                return updated
            }
            return existing
        }
        val created = UdhaarPersonEntity(
            id = UUID.randomUUID().toString(),
            fullName = trimmed,
            mobileNumber = mobileNumber.trim(),
            notes = notes.trim()
        )
        personDao.upsert(created)
        return created
    }

    suspend fun savePerson(person: UdhaarPersonEntity) {
        personDao.upsert(person.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deletePerson(personId: String) {
        personDao.deleteById(personId)
    }

    suspend fun saveUdhaarEntry(entry: UdhaarEntryEntity) {
        udhaarEntryDao.upsert(entry.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteUdhaarEntry(id: String) {
        udhaarEntryDao.deleteById(id)
    }

    // Backup & Restore (Includes ALL bill attachments + Base64 binary files!)
    suspend fun buildBackupSnapshot(
        languageCode: String,
        themeCode: String,
        remindersEnabled: Boolean,
        appVersion: String = "1.1"
    ): BackupPayload {
        val attachments = attachmentDao.getAll()
        val blobs = AttachmentStorage.encodeAttachmentsForBackup(attachments)
        return BackupPayload(
            schemaVersion = 2,
            appVersion = appVersion,
            exportedAtMillis = System.currentTimeMillis(),
            language = languageCode,
            themeMode = themeCode,
            remindersEnabled = remindersEnabled,
            categories = categoryDao.getAll(),
            personalTransactions = personalDao.getAll(),
            udhaarPersons = personDao.getAll(),
            udhaarEntries = udhaarEntryDao.getAll(),
            billAttachments = attachments,
            attachmentBlobs = blobs
        )
    }

    suspend fun restoreFromBackup(payload: BackupPayload, replaceExisting: Boolean, context: Context? = null) {
        val restoredAttachments = if (context != null && payload.billAttachments.isNotEmpty()) {
            AttachmentStorage.restoreAttachmentBlobs(context, payload.billAttachments, payload.attachmentBlobs)
        } else {
            payload.billAttachments
        }

        database.withTransaction {
            if (replaceExisting) {
                attachmentDao.deleteAll()
                udhaarEntryDao.deleteAll()
                personDao.deleteAll()
                personalDao.deleteAll()
                categoryDao.deleteAll()
            }
            val mergedCategories = (DefaultCategories.all + payload.categories).distinctBy { it.id }
            categoryDao.insertAll(mergedCategories)
            personDao.insertAll(payload.udhaarPersons.distinctBy { it.id })
            personalDao.insertAll(payload.personalTransactions.distinctBy { it.id })
            udhaarEntryDao.insertAll(payload.udhaarEntries.distinctBy { it.id })
            if (restoredAttachments.isNotEmpty()) {
                attachmentDao.insertAll(restoredAttachments.distinctBy { it.id })
            }
        }
    }
}
