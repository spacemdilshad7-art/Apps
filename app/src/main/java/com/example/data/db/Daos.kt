package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY type ASC, sortOrder ASC, nameEn ASC")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY type ASC, sortOrder ASC, nameEn ASC")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM personal_transactions WHERE categoryId = :categoryId")
    suspend fun transactionCountForCategory(categoryId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(categories: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(category: CategoryEntity)

    @Update
    suspend fun update(category: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM categories")
    suspend fun deleteAll()
}

@Dao
interface PersonalTransactionDao {
    @Query("SELECT * FROM personal_transactions ORDER BY timestampMillis DESC, createdAt DESC")
    fun observeAll(): Flow<List<PersonalTransactionEntity>>

    @Query("SELECT * FROM personal_transactions ORDER BY timestampMillis DESC, createdAt DESC")
    suspend fun getAll(): List<PersonalTransactionEntity>

    @Query("SELECT * FROM personal_transactions WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PersonalTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(transaction: PersonalTransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(transactions: List<PersonalTransactionEntity>)

    @Update
    suspend fun update(transaction: PersonalTransactionEntity)

    @Query("DELETE FROM personal_transactions WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM personal_transactions")
    suspend fun deleteAll()
}

@Dao
interface UdhaarPersonDao {
    @Query("SELECT * FROM udhaar_persons ORDER BY fullName COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<UdhaarPersonEntity>>

    @Query("SELECT * FROM udhaar_persons ORDER BY fullName COLLATE NOCASE ASC")
    suspend fun getAll(): List<UdhaarPersonEntity>

    @Query("SELECT * FROM udhaar_persons WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): UdhaarPersonEntity?

    @Query("SELECT * FROM udhaar_persons WHERE LOWER(TRIM(fullName)) = LOWER(TRIM(:name)) LIMIT 1")
    suspend fun findByExactName(name: String): UdhaarPersonEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(person: UdhaarPersonEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(persons: List<UdhaarPersonEntity>)

    @Update
    suspend fun update(person: UdhaarPersonEntity)

    @Query("DELETE FROM udhaar_persons WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM udhaar_persons")
    suspend fun deleteAll()
}

@Dao
interface UdhaarEntryDao {
    @Query("SELECT * FROM udhaar_entries ORDER BY timestampMillis DESC, createdAt DESC")
    fun observeAll(): Flow<List<UdhaarEntryEntity>>

    @Query("SELECT * FROM udhaar_entries ORDER BY timestampMillis DESC, createdAt DESC")
    suspend fun getAll(): List<UdhaarEntryEntity>

    @Query("SELECT * FROM udhaar_entries WHERE personId = :personId ORDER BY timestampMillis DESC, createdAt DESC")
    fun observeForPerson(personId: String): Flow<List<UdhaarEntryEntity>>

    @Query("SELECT * FROM udhaar_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): UdhaarEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: UdhaarEntryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entries: List<UdhaarEntryEntity>)

    @Update
    suspend fun update(entry: UdhaarEntryEntity)

    @Query("DELETE FROM udhaar_entries WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM udhaar_entries")
    suspend fun deleteAll()
}

@Dao
interface BillAttachmentDao {
    @Query("SELECT * FROM bill_attachments ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BillAttachmentEntity>>

    @Query("SELECT * FROM bill_attachments ORDER BY createdAt DESC")
    suspend fun getAll(): List<BillAttachmentEntity>

    @Query("SELECT * FROM bill_attachments WHERE transactionId = :transactionId ORDER BY createdAt DESC")
    suspend fun getForTransaction(transactionId: String): List<BillAttachmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(attachment: BillAttachmentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(attachments: List<BillAttachmentEntity>)

    @Query("DELETE FROM bill_attachments WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM bill_attachments WHERE transactionId = :transactionId")
    suspend fun deleteForTransaction(transactionId: String)

    @Query("DELETE FROM bill_attachments")
    suspend fun deleteAll()
}
