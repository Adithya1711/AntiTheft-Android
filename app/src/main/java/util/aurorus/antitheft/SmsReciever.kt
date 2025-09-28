package util.aurorus.antitheft

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.telephony.SmsMessage
import android.widget.Toast
import androidx.localbroadcastmanager.content.LocalBroadcastManager

class SmsReceiver : BroadcastReceiver() {
    companion object {
        const val VERIFICATION_COMPLETE_ACTION = "util.aurorus.antitheft.VERIFICATION_COMPLETE"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "android.provider.Telephony.SMS_RECEIVED") return

        val bundle = intent.extras ?: return
        val pdus = bundle.get("pdus") as? Array<*> ?: return

        for (pdu in pdus) {
            val message = SmsMessage.createFromPdu(pdu as ByteArray)
            val sender = message.displayOriginatingAddress
            val messageBody = message.displayMessageBody.trim().uppercase()

            handleSmsCommand(context, sender, messageBody)
        }
    }

    private fun handleSmsCommand(context: Context, sender: String, message: String) {
        val prefs = context.getSharedPreferences("antitheft_prefs", Context.MODE_PRIVATE)
        val pendingNumber = prefs.getString("pending_number", null)
        val authorizedNumber = prefs.getString("authorized_number", null)
        val isVerified = prefs.getBoolean("is_verified", false)

        when {
            // Handle verification
            pendingNumber != null && sender.contains(pendingNumber.replace("+", "")) && message == "CHECKING" -> {
                prefs.edit()
                    .putString("authorized_number", pendingNumber)
                    .putBoolean("is_verified", true)
                    .remove("pending_number")
                    .apply()

                Toast.makeText(context, "Phone verified successfully!", Toast.LENGTH_LONG).show()

                // Send broadcast to update UI
                val verificationIntent = Intent(VERIFICATION_COMPLETE_ACTION)
                LocalBroadcastManager.getInstance(context).sendBroadcast(verificationIntent)
            }

            // Handle commands from authorized number
            isVerified && authorizedNumber != null && sender.contains(authorizedNumber.replace("+", "")) -> {
                when (message) {
                    "LOCK" -> {
                        lockDevice(context)
                    }
                }
            }
        }
    }

    private fun lockDevice(context: Context) {
        val devicePolicyManager = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val componentName = ComponentName(context, AntiTheftDeviceAdmin::class.java)

        if (devicePolicyManager.isAdminActive(componentName)) {
            devicePolicyManager.lockNow()
            Toast.makeText(context, "Device locked", Toast.LENGTH_SHORT).show()
        } else {
            val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, componentName)
                putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Enable device admin to allow remote lock")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }
    }
}