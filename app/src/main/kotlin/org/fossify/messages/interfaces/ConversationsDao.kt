package org.fossify.messages.interfaces

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import org.fossify.messages.models.Conversation
import org.fossify.messages.models.ConversationWithSnippetOverride

private const val LATEST_SNIPPET = "SELECT (SELECT body FROM messages " +
    "LEFT OUTER JOIN recycle_bin_messages ON messages.id = recycle_bin_messages.id " +
    "WHERE recycle_bin_messages.id IS NULL AND messages.thread_id = conversations.thread_id " +
    "ORDER BY messages.date DESC LIMIT 1) as new_snippet, conversations.*"

/** Threads the user has filed under Spam never appear in the main list, the archive, or search. */
internal const val NOT_SPAM = "thread_id NOT IN (SELECT thread_id FROM spam_status WHERE is_spam = 1)"

@Dao
interface ConversationsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertOrUpdate(conversation: Conversation): Long

    @Query(
        "$LATEST_SNIPPET FROM conversations WHERE archived = 0 AND $NOT_SPAM"
    )
    fun getNonArchivedWithLatestSnippet(): List<ConversationWithSnippetOverride>

    fun getNonArchived(): List<Conversation> {
        return getNonArchivedWithLatestSnippet().map { it.toConversation() }
    }

    @Query(
        "$LATEST_SNIPPET FROM conversations WHERE archived = 1 AND $NOT_SPAM"
    )
    fun getAllArchivedWithLatestSnippet(): List<ConversationWithSnippetOverride>

    fun getAllArchived(): List<Conversation> {
        return getAllArchivedWithLatestSnippet().map { it.toConversation() }
    }

    @Query(
        "$LATEST_SNIPPET FROM conversations " +
            "INNER JOIN spam_status ON spam_status.thread_id = conversations.thread_id " +
            "WHERE spam_status.is_spam = 1"
    )
    fun getAllSpamWithLatestSnippet(): List<ConversationWithSnippetOverride>

    fun getAllSpam(): List<Conversation> {
        return getAllSpamWithLatestSnippet().map { it.toConversation() }
    }

    @Query("SELECT (SELECT body FROM messages LEFT OUTER JOIN recycle_bin_messages ON messages.id = recycle_bin_messages.id WHERE recycle_bin_messages.id IS NOT NULL AND messages.thread_id = conversations.thread_id ORDER BY messages.date DESC LIMIT 1) as new_snippet, * FROM conversations WHERE (SELECT COUNT(*) FROM messages LEFT OUTER JOIN recycle_bin_messages ON messages.id = recycle_bin_messages.id WHERE recycle_bin_messages.id IS NOT NULL AND messages.thread_id = conversations.thread_id) > 0")
    fun getAllWithMessagesInRecycleBinWithLatestSnippet(): List<ConversationWithSnippetOverride>

    fun getAllWithMessagesInRecycleBin(): List<Conversation> {
        return getAllWithMessagesInRecycleBinWithLatestSnippet().map { it.toConversation() }
    }

    @Query("SELECT * FROM conversations WHERE thread_id = :threadId")
    fun getConversationWithThreadId(threadId: Long): Conversation?

    @Query("SELECT * FROM conversations WHERE read = 0 AND $NOT_SPAM")
    fun getUnreadConversations(): List<Conversation>

    @Query("SELECT * FROM conversations WHERE title LIKE :text AND $NOT_SPAM")
    fun getConversationsWithText(text: String): List<Conversation>

    @Query("UPDATE conversations SET read = 1 WHERE thread_id = :threadId")
    fun markRead(threadId: Long)

    @Query("UPDATE conversations SET read = 0 WHERE thread_id = :threadId")
    fun markUnread(threadId: Long)

    @Query("UPDATE conversations SET archived = 1 WHERE thread_id = :threadId")
    fun moveToArchive(threadId: Long)

    @Query("UPDATE conversations SET archived = 0 WHERE thread_id = :threadId")
    fun unarchive(threadId: Long)

    @Query("DELETE FROM conversations WHERE thread_id = :threadId")
    fun deleteThreadId(threadId: Long)
}
