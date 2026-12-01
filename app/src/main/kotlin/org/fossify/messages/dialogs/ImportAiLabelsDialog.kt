package org.fossify.messages.dialogs

import androidx.appcompat.app.AlertDialog
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.extensions.getAlertDialogBuilder
import org.fossify.commons.extensions.setupDialogStuff
import org.fossify.commons.extensions.showKeyboard
import org.fossify.commons.extensions.toast
import org.fossify.messages.R
import org.fossify.messages.databinding.DialogImportAiLabelsBinding

/** Lets the user paste the AI assistant's whole JSON answer, or fall back to picking a file. */
class ImportAiLabelsDialog(
    val activity: BaseSimpleActivity,
    private val onChooseFile: () -> Unit,
    private val onPasted: (String) -> Unit
) {
    init {
        val binding = DialogImportAiLabelsBinding.inflate(activity.layoutInflater)

        activity.getAlertDialogBuilder()
            .setPositiveButton(R.string.import_action, null)
            .setNeutralButton(R.string.ai_import_choose_file, null)
            .setNegativeButton(org.fossify.commons.R.string.cancel, null)
            .apply {
                activity.setupDialogStuff(binding.root, this, R.string.import_ai_labels) { alertDialog ->
                    alertDialog.showKeyboard(binding.importAiLabelsEdittext)
                    alertDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val text = binding.importAiLabelsEdittext.text?.toString().orEmpty()
                        if (text.isBlank()) {
                            activity.toast(R.string.ai_import_paste_empty)
                        } else {
                            alertDialog.dismiss()
                            onPasted(text)
                        }
                    }
                    alertDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                        alertDialog.dismiss()
                        onChooseFile()
                    }
                }
            }
    }
}
