package org.fossify.messages.activities

import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.TextView
import java.util.concurrent.Executors
import org.fossify.commons.extensions.beGone
import org.fossify.commons.extensions.beVisible
import org.fossify.commons.extensions.formatDateOrTime
import org.fossify.commons.extensions.getContrastColor
import org.fossify.commons.extensions.getProperPrimaryColor
import org.fossify.commons.extensions.getProperTextColor
import org.fossify.commons.extensions.notificationManager
import org.fossify.commons.extensions.viewBinding
import org.fossify.commons.helpers.NavigationIcon
import org.fossify.commons.helpers.ensureBackgroundThread
import org.fossify.messages.R
import org.fossify.messages.databinding.ActivitySpamLabelBinding
import org.fossify.messages.dialogs.SpamProgressDialog
import org.fossify.messages.extensions.spamStatusDB
import org.fossify.messages.helpers.refreshConversations
import org.fossify.messages.helpers.spam.CandidateThread
import org.fossify.messages.helpers.spam.loadSpamSnapshot
import org.fossify.messages.helpers.spam.setThreadSpamStatus
import org.fossify.messages.helpers.spam.sortCandidatesForLabelling

/** Walks through unlabelled conversations one at a time: Spam, Not spam or Skip, with undo. */
class SpamLabelActivity : SimpleActivity() {
    private class HistoryEntry(val index: Int, val labelled: Boolean)

    private val binding by viewBinding(ActivitySpamLabelBinding::inflate)
    private var candidates: List<CandidateThread> = emptyList()
    private var index = 0
    private var labelledCount = 0
    private var changed = false
    private val history = ArrayList<HistoryEntry>()

    // label and undo writes must reach the database in the order the user tapped them
    private val writer = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(binding.root)

        setupEdgeToEdge(padBottomImeAndSystem = listOf(binding.spamLabelHolder))
        setupMaterialScrollListener(
            scrollingView = binding.spamLabelScrollview,
            topAppBar = binding.spamLabelAppbar
        )
        setupButtons()
        loadCandidates()
    }

    override fun onResume() {
        super.onResume()
        setupTopAppBar(binding.spamLabelAppbar, NavigationIcon.Arrow)
    }

    override fun onDestroy() {
        super.onDestroy()
        writer.shutdown()
    }

    override fun onPause() {
        super.onPause()
        if (changed) {
            changed = false
            refreshConversations()
        }
    }

    private fun setupButtons() = binding.apply {
        val primary = getProperPrimaryColor()
        listOf(spamLabelSpam, spamLabelNotSpam, spamLabelSkip).forEach { button ->
            button.setBackgroundColor(primary)
            button.setTextColor(primary.getContrastColor())
        }
        spamLabelUndo.setTextColor(primary)

        spamLabelSpam.setOnClickListener { label(true) }
        spamLabelNotSpam.setOnClickListener { label(false) }
        spamLabelSkip.setOnClickListener { skip() }
        spamLabelUndo.setOnClickListener { undo() }
    }

    private fun loadCandidates() {
        val progress = SpamProgressDialog(this, getString(R.string.spam_reading_messages))
        ensureBackgroundThread {
            val sorted = try {
                sortCandidatesForLabelling(loadSpamSnapshot().candidates())
            } catch (_: Exception) {
                emptyList()
            }
            runOnUiThread {
                candidates = sorted
                progress.dismiss()
                showCurrent()
            }
        }
    }

    private fun showCurrent() = binding.apply {
        spamLabelUndo.isEnabled = history.isNotEmpty()
        spamLabelProgress.text = getString(R.string.label_progress, labelledCount, candidates.size)

        if (index >= candidates.size) {
            spamLabelSender.beGone()
            spamLabelScrollview.beGone()
            spamLabelButtons.beGone()
            spamLabelDone.beVisible()
            spamLabelDone.setTextColor(getProperTextColor())
            return@apply
        }

        spamLabelDone.beGone()
        spamLabelSender.visibility = View.VISIBLE
        spamLabelScrollview.visibility = View.VISIBLE
        spamLabelButtons.visibility = View.VISIBLE

        val thread = candidates[index]
        spamLabelSender.text = thread.address
        spamLabelSender.setTextColor(getProperTextColor())
        spamLabelMessages.removeAllViews()
        thread.messages.take(MAX_MESSAGES_SHOWN).forEach { message ->
            val date = message.date.formatDateOrTime(this@SpamLabelActivity, false, true)
            spamLabelMessages.addView(createMessageView(this@SpamLabelActivity, date, DATE_ALPHA, true))
            spamLabelMessages.addView(createMessageView(this@SpamLabelActivity, message.body, 1f, false))
        }
        spamLabelScrollview.scrollTo(0, 0)
    }

    private fun label(isSpam: Boolean) {
        val thread = candidates.getOrNull(index) ?: return
        history.add(HistoryEntry(index, true))
        labelledCount++
        index++
        changed = true
        showCurrent()

        writer.execute {
            try {
                setThreadSpamStatus(thread.threadId, isSpam)
                if (isSpam) notificationManager.cancel(thread.threadId.hashCode())
            } catch (_: Exception) {
            }
        }
    }

    private fun skip() {
        if (index >= candidates.size) return
        history.add(HistoryEntry(index, false))
        index++
        showCurrent()
    }

    private fun undo() {
        val entry = history.removeLastOrNull() ?: return
        index = entry.index
        if (entry.labelled) {
            labelledCount--
            changed = true
            val threadId = candidates[entry.index].threadId
            writer.execute {
                try {
                    spamStatusDB.delete(threadId)
                } catch (_: Exception) {
                }
            }
        }
        showCurrent()
    }
}

private const val MAX_MESSAGES_SHOWN = 10
private const val DATE_TEXT_SIZE = 12f
private const val BODY_TEXT_SIZE = 16f
private const val DATE_ALPHA = 0.6f

private fun createMessageView(context: Context, text: String, alpha: Float, isDate: Boolean): TextView {
    return TextView(context).apply {
        this.text = text
        this.alpha = alpha
        setTextColor(context.getProperTextColor())
        textSize = if (isDate) DATE_TEXT_SIZE else BODY_TEXT_SIZE
        setTextIsSelectable(!isDate)
        val top = if (isDate) resources.getDimensionPixelSize(org.fossify.commons.R.dimen.medium_margin) else 0
        setPadding(0, top, 0, 0)
    }
}
