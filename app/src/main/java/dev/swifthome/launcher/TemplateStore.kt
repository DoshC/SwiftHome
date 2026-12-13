package dev.swifthome.launcher

import android.content.Context
import androidx.core.content.edit

/** Persists the selected [Template] in a tiny SharedPreferences file. */
class TemplateStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** `null` until the user has picked a template (first launch). */
    val selected: Template?
        get() = Template.fromId(prefs.getString(KEY_TEMPLATE, null))

    val current: Template
        get() = selected ?: Template.DEFAULT

    fun select(template: Template) {
        prefs.edit { putString(KEY_TEMPLATE, template.id) }
    }

    private companion object {
        const val PREFS = "swifthome"
        const val KEY_TEMPLATE = "template"
    }
}
