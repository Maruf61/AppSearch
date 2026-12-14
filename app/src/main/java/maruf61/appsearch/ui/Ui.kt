package maruf61.appsearch.ui

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import android.content.Context
import android.util.AttributeSet
import android.view.KeyEvent
import maruf61.appsearch.R

object Ui {

    fun themeFor(setting: String): Int = when (setting) {
        "light" -> R.style.AppTheme_Light
        "dark" -> R.style.AppTheme_Dark
        "black" -> R.style.AppTheme_Black
        else -> R.style.AppTheme
    }

    fun popupThemeFor(setting: String): Int = when (setting) {
        "light" -> R.style.AppTheme_Popup_Light
        "dark" -> R.style.AppTheme_Popup_Dark
        "black" -> R.style.AppTheme_Popup_Black
        else -> R.style.AppTheme_Popup
    }

    /**
     * Draws behind the system bars and pads [root] by the bars, the display cutout and the
     * keyboard, so content is never hidden. Older versions keep the classic resizing window.
     */
    fun fitSystemBars(activity: Activity, root: View) {
        if (Build.VERSION.SDK_INT >= 30) {
            activity.window.setDecorFitsSystemWindows(false)
            root.setOnApplyWindowInsetsListener { v, insets ->
                val i = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
                )
                v.setPadding(i.left, i.top, i.right, i.bottom)
                WindowInsets.CONSUMED
            }
        }
    }

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()
}

/** Search field that reports the back key while the keyboard is open, which a normal activity never sees. */
class SearchEditText @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : EditText(context, attrs) {

    /** Return true to consume the back press. */
    var onBackWhileEditing: (() -> Boolean)? = null

    override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
            if (onBackWhileEditing?.invoke() == true) return true
        }
        return super.onKeyPreIme(keyCode, event)
    }
}
