package us.areaz.elliptical.ui

import android.app.Activity
import android.app.AlertDialog
import android.text.InputFilter
import android.text.InputType
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import us.areaz.elliptical.Hub
import us.areaz.elliptical.storage.Rider
import us.areaz.elliptical.storage.Store

/** Name a new rider, or change one. */
fun Activity.askRider(r: Rider?, go: (Page) -> Unit) {
    val field = EditText(this).apply {
        setText(r?.name ?: "")
        setSelection(text.length)
        hint = "Name"
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        filters = arrayOf(InputFilter.LengthFilter(16))
    }
    val b = AlertDialog.Builder(this).setTitle(if (r == null) "Add rider" else "Edit rider")
        .setView(FrameLayout(this).apply { setPadding(px(40), px(10), px(40), 0); addView(field) })
        .setPositiveButton("Save") { _, _ ->
            val name = field.text.toString()
            if (Store.tidy(name).isEmpty()) return@setPositiveButton
            if (r == null) { Hub.add(name); go(Page.HOME) } else { Hub.rename(r, name); go(Page.WHO) }
        }
        .setNegativeButton("Cancel", null)
    if (r != null) b.setNeutralButton("Remove") { _, _ -> askRemove(r, go) }
    val d = b.create()
    d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    d.show()
    field.requestFocus()
}

private fun Activity.askRemove(r: Rider, go: (Page) -> Unit) {
    AlertDialog.Builder(this).setTitle("Remove ${r.name}?").setMessage("Their saved rides go too. This can't be undone.")
        .setPositiveButton("Remove") { _, _ -> Hub.remove(r); go(Page.WHO) }
        .setNegativeButton("Keep", null)
        .show()
}
