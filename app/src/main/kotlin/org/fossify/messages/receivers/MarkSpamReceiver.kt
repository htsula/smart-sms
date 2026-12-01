package org.fossify.messages.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.fossify.commons.extensions.notificationManager
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.messages.extensions.conversationsDB
import org.fossify.messages.extensions.markThreadMessagesRead
import org.fossify.messages.helpers.MARK_SPAM
import org.fossify.messages.helpers.THREAD_ID
import org.fossify.messages.helpers.refreshConversations
import org.fossify.messages.helpers.spam.learnThread
import org.fossify.messages.helpers.spam.setThreadSpamStatus

class MarkSpamReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            MARK_SPAM -> {
                val threadId = intent.getLongExtra(THREAD_ID, 0L)
                context.notificationManager.cancel(threadId.hashCode())
                val pending = goAsync()
                val appContext = context.applicationContext
                ensureBackgroundThread {
                    try {
                        appContext.setThreadSpamStatus(threadId, true)
                        appContext.markThreadMessagesRead(threadId)
                        try {
                            appContext.conversationsDB.markRead(threadId)
                        } catch (_: Exception) {
                        }
                        // only what arrived since the user last replied: older messages are not obviously spam
                        appContext.learnThread(threadId, isSpam = true, sinceLastOutgoing = true)
                        refreshConversations()
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}
