package org.fossify.messages.dialogs

import android.app.Activity
import androidx.appcompat.app.AlertDialog
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.messages.databinding.DialogSpamProgressBinding

/** Non-cancelable "please wait" dialog for the spam filter's longer background jobs. */
class SpamProgressDialog(private val activity: Activity, message: String) {
    private var dialog: AlertDialog? = null
    private var dismissed = false

    init {
        val binding = DialogSpamProgressBinding.inflate(activity.layoutInflater)
        binding.spamProgressMessage.text = message
        activity.getAlertDialogBuilder()
            .setCancelable(false)
            .apply {
                activity.setupDialogStuff(binding.root, this, cancelOnTouchOutside = false) { alertDialog ->
                    dialog = alertDialog
                    if (dismissed) alertDialog.dismiss()
                }
            }
    }

    fun dismiss() {
        activity.runOnUiThread {
            dismissed = true
            dialog?.dismiss()
        }
    }
}
