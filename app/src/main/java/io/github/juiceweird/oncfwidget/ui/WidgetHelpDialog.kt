package io.github.juiceweird.oncfwidget.ui

import android.app.Dialog
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.DialogInterface
import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.juiceweird.oncfwidget.R
import io.github.juiceweird.oncfwidget.widget.WidgetViews

class WidgetHelpDialog : DialogFragment() {
    private val isOffer: Boolean get() = requireArguments().getBoolean(ARG_OFFER)

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val activity = requireActivity() as MainActivity
        val dialog = MaterialAlertDialogBuilder(activity)
        if (isOffer) {
            dialog.setTitle(R.string.widget_help_offer_title)
                .setMessage(R.string.widget_help_offer_message)
                .setNegativeButton(R.string.widget_help_ignore) { _, _ -> markOfferHandled(activity) }
                .setPositiveButton(R.string.widget_help_show_me) { _, _ ->
                    markOfferHandled(activity)
                    dismiss()
                    showGuide(activity)
                }
        } else {
            dialog.setTitle(R.string.widget_help_guide_title)
            if (AppWidgetManager.getInstance(activity).isRequestPinAppWidgetSupported) {
                dialog.setMessage(getString(R.string.widget_help_guide_message, getString(R.string.widget_help_add_action)))
                    .setNegativeButton(R.string.widget_help_close, null)
                    .setPositiveButton(R.string.widget_help_choose_stations) { _, _ ->
                        activity.addWidget(guided = true)
                    }
            } else {
                dialog.setMessage(R.string.widget_help_home_screen_message)
                    .setPositiveButton(R.string.widget_help_close, null)
            }
        }
        return dialog.create()
    }

    override fun onCancel(dialog: DialogInterface) {
        super.onCancel(dialog)
        if (isOffer) markOfferHandled(requireContext())
    }

    companion object {
        private const val PREFS = "widget_help"
        private const val KEY_OFFER_HANDLED = "offer_handled"
        private const val ARG_OFFER = "offer"
        private const val OFFER_TAG = "widget_help_offer"
        private const val GUIDE_TAG = "widget_help_guide"

        internal fun offerOnFirstLaunch(activity: MainActivity) {
            if (preferences(activity).getBoolean(KEY_OFFER_HANDLED, false)) return
            if (WidgetViews.placedWidgetIds(activity).isNotEmpty()) {
                markOfferHandled(activity)
                return
            }
            show(activity, isOffer = true)
        }

        internal fun showGuide(activity: MainActivity) = show(activity, isOffer = false)

        private fun show(activity: MainActivity, isOffer: Boolean) {
            val manager = activity.supportFragmentManager
            val tag = if (isOffer) OFFER_TAG else GUIDE_TAG
            if (manager.isStateSaved || manager.findFragmentByTag(tag) != null) return
            WidgetHelpDialog().apply { arguments = bundleOf(ARG_OFFER to isOffer) }.showNow(manager, tag)
        }

        private fun preferences(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        private fun markOfferHandled(context: Context) {
            preferences(context).edit().putBoolean(KEY_OFFER_HANDLED, true).apply()
        }
    }
}
