package org.fossify.messages.interfaces

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import org.fossify.messages.models.SpamStatus

@Dao
interface SpamStatusDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertOrUpdate(status: SpamStatus)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertOrUpdateAll(statuses: List<SpamStatus>)

    @Query("SELECT * FROM spam_status WHERE thread_id = :threadId")
    fun get(threadId: Long): SpamStatus?

    @Query("SELECT * FROM spam_status")
    fun getAll(): List<SpamStatus>

    @Query("SELECT COUNT(*) FROM spam_status WHERE is_spam = 1")
    fun getSpamCount(): Int

    @Query("DELETE FROM spam_status WHERE thread_id = :threadId")
    fun delete(threadId: Long)
}
