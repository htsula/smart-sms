package org.fossify.messages.models

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * User's verdict on a thread. Kept in its own table because conversation rows are replaced on every refresh.
 * No row means unlabelled; [isSpam] = false means the user marked the thread "not spam".
 */
@Entity(tableName = "spam_status")
data class SpamStatus(
    @PrimaryKey @ColumnInfo(name = "thread_id") var threadId: Long,
    @ColumnInfo(name = "is_spam") var isSpam: Boolean,
    @ColumnInfo(name = "updated_ts") var updatedTs: Long,
)
