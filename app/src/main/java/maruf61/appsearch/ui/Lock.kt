package maruf61.appsearch.ui

import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.text.InputType
import android.util.Base64
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import maruf61.appsearch.R
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Protection for the hidden-apps list: either the phone's own fingerprint / screen lock,
 * or a password chosen for this app. Kept in its own preference file so it is never part
 * of a backup. The password itself is not stored, only a salted PBKDF2 hash.
 */
object Lock {

    const val OFF = "off"
    const val DEVICE = "device"
    const val PASSWORD = "password"

    private const val ITERATIONS = 120_000

    private fun sp(context: Context) = context.getSharedPreferences("lock", Context.MODE_PRIVATE)

    /** Starts an edit that drops the old protection but keeps the concealed flag. */
    private fun reset(context: Context) =
        sp(context).edit().clear().putBoolean("concealed", concealed(context))

    /** When true, everything about hidden apps is left out of the interface until revealed. */
    fun concealed(context: Context): Boolean = sp(context).getBoolean("concealed", false)

    fun setConcealed(context: Context, value: Boolean) {
        sp(context).edit().putBoolean("concealed", value).apply()
    }

    fun mode(context: Context): String = sp(context).getString("mode", OFF) ?: OFF

    fun enabled(context: Context) = mode(context) != OFF

    /** Fingerprint / screen lock needs Android 11 and a screen lock that is set up. */
    fun deviceLockAvailable(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 30 && context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun setOff(context: Context) {
        reset(context).apply()
    }

    fun setDevice(context: Context) {
        reset(context).putString("mode", DEVICE).apply()
    }

    fun setPassword(context: Context, password: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        reset(context)
            .putString("mode", PASSWORD)
            .putString("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("hash", Base64.encodeToString(hash(password, salt), Base64.NO_WRAP))
            .apply()
    }

    /** Runs [onSuccess] once the user has proved who they are; at once when protection is off. */
    fun authenticate(activity: Activity, onSuccess: () -> Unit) {
        when (mode(activity)) {
            DEVICE -> if (deviceLockAvailable(activity)) {
                devicePrompt(activity, onSuccess)
            } else {
                // The phone no longer has a screen lock (removing it needed the old one), so
                // there is nothing left to check against. Switch protection off instead of locking out.
                setOff(activity)
                Toast.makeText(activity, R.string.lock_device_removed, Toast.LENGTH_LONG).show()
                onSuccess()
            }
            PASSWORD -> passwordPrompt(activity, onSuccess)
            else -> onSuccess()
        }
    }

    /** The system fingerprint / PIN / pattern prompt. */
    fun devicePrompt(activity: Activity, onSuccess: () -> Unit) {
        if (Build.VERSION.SDK_INT < 30 || !deviceLockAvailable(activity)) {
            Toast.makeText(activity, R.string.lock_device_unavailable, Toast.LENGTH_LONG).show()
            return
        }
        val prompt = BiometricPrompt.Builder(activity)
            .setTitle(activity.getString(R.string.lock_prompt_title))
            .setSubtitle(activity.getString(R.string.lock_prompt_subtitle))
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()
        prompt.authenticate(
            CancellationSignal(), activity.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (!activity.isFinishing && !activity.isDestroyed) onSuccess()
                }
            },
        )
    }

    private fun passwordPrompt(activity: Activity, onSuccess: () -> Unit) {
        val input = passwordField(activity, R.string.lock_password_hint)
        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.lock_prompt_title)
            .setView(wrap(activity, input))
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.setOnShowListener {
            // Set here so a wrong password keeps the dialog open.
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (check(activity, input.text.toString())) {
                    dialog.dismiss()
                    onSuccess()
                } else {
                    input.text.clear()
                    input.error = activity.getString(R.string.lock_wrong_password)
                }
            }
        }
        dialog.show()
        input.requestFocus()
    }

    /** Asks for a new password twice and stores it. */
    fun choosePassword(activity: Activity, onDone: () -> Unit) {
        val first = passwordField(activity, R.string.lock_new_password)
        val second = passwordField(activity, R.string.lock_repeat_password)
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val pad = Ui.dp(activity, 20)
            setPadding(pad, Ui.dp(activity, 8), pad, 0)
            addView(first)
            addView(second)
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.lock_set_password)
            .setMessage(R.string.lock_set_password_message)
            .setView(box)
            .setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val a = first.text.toString()
                when {
                    a.length < 4 -> first.error = activity.getString(R.string.lock_too_short)
                    a != second.text.toString() -> second.error = activity.getString(R.string.lock_mismatch)
                    else -> {
                        setPassword(activity, a)
                        dialog.dismiss()
                        onDone()
                    }
                }
            }
        }
        dialog.show()
        first.requestFocus()
    }

    private fun check(context: Context, password: String): Boolean {
        val sp = sp(context)
        val salt = Base64.decode(sp.getString("salt", "") ?: "", Base64.NO_WRAP)
        val expected = Base64.decode(sp.getString("hash", "") ?: "", Base64.NO_WRAP)
        return expected.isNotEmpty() && MessageDigest.isEqual(expected, hash(password, salt))
    }

    private fun hash(password: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)).encoded

    private fun passwordField(activity: Activity, hintRes: Int) = EditText(activity).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        setHint(hintRes)
        maxLines = 1
    }

    private fun wrap(activity: Activity, view: EditText) = LinearLayout(activity).apply {
        val pad = Ui.dp(activity, 20)
        setPadding(pad, Ui.dp(activity, 8), pad, 0)
        addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }
}
