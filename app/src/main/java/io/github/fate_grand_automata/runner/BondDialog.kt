package io.github.fate_grand_automata.runner

import android.app.Service
import androidx.appcompat.app.AlertDialog
import dagger.hilt.android.scopes.ServiceScoped
import io.github.fate_grand_automata.scripts.models.BondReport
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.ui.runner.BondPopUp
import io.github.fate_grand_automata.util.FakedComposeView
import io.github.fate_grand_automata.util.showOverlayDialog
import javax.inject.Inject

/** Shows [BondPopUp] over FGO. Only use this on the main thread. */
@ServiceScoped
class BondDialog @Inject constructor(private val service: Service, private val preferences: IPreferences) {
    private var dialog: AlertDialog? = null
    private var isMinimized = false

    /** @param onContinue called once the pop-up is closed, if the script should carry on */
    fun show(report: BondReport, onContinue: () -> Unit) {
        val composeView = FakedComposeView(service) {
            BondPopUp(
                report = report,
                limits = preferences.selectedServerConfigPref,
                onMinimize = {
                    isMinimized = true
                    dialog?.hide()
                },
                onStayPaused = ::dismiss,
                onContinue = {
                    dismiss()
                    onContinue()
                },
            )
        }

        dialog = showOverlayDialog(service, acceptsTyping = true) {
            setView(composeView.view)

            setOnDismissListener {
                composeView.close()
                dialog = null
                isMinimized = false
            }
        }
    }

    /** Brings back a minimized pop-up as it was left. Returns false if there is none. */
    fun restore(): Boolean {
        if (!isMinimized) return false

        isMinimized = false
        dialog?.show()

        return true
    }

    fun dismiss() {
        dialog?.dismiss()
    }
}
