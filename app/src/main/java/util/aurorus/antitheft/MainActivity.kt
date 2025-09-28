package util.aurorus.antitheft

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager

class MainActivity : ComponentActivity() {
    private lateinit var devicePolicyManager: DevicePolicyManager
    private lateinit var componentName: ComponentName
    private lateinit var verificationReceiver: BroadcastReceiver
    private var onVerificationComplete: (() -> Unit)? = null

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        // Handle permission results
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        devicePolicyManager = getSystemService(DEVICE_POLICY_SERVICE) as DevicePolicyManager
        componentName = ComponentName(this, AntiTheftDeviceAdmin::class.java)

        // Setup verification receiver
        verificationReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                onVerificationComplete?.invoke()
            }
        }

        if (!hasRequiredPermissions()) {
            requestPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.RECEIVE_SMS,
                    Manifest.permission.READ_SMS,
                    Manifest.permission.SEND_SMS
                )
            )
        }

        if (!devicePolicyManager.isAdminActive(componentName)) {
            promptEnableDeviceAdmin()
        }

        setContent {
            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AntiTheftApp(
                        onSetVerificationListener = { listener ->
                            onVerificationComplete = listener
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        LocalBroadcastManager.getInstance(this).registerReceiver(
            verificationReceiver,
            IntentFilter(SmsReceiver.VERIFICATION_COMPLETE_ACTION)
        )
    }

    override fun onPause() {
        super.onPause()
        LocalBroadcastManager.getInstance(this).unregisterReceiver(verificationReceiver)
    }

    private fun promptEnableDeviceAdmin() {
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, componentName)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Enable device admin to allow remote device lock functionality"
            )
        }
        startActivity(intent)
    }

    private fun hasRequiredPermissions(): Boolean {
        return arrayOf(
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_SMS,
            Manifest.permission.SEND_SMS
        ).all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }
}

@Composable
fun AntiTheftApp(onSetVerificationListener: (() -> Unit) -> Unit) {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("antitheft_prefs", ComponentActivity.MODE_PRIVATE)

    var phoneNumber by remember { mutableStateOf("") }
    var verificationState by remember {
        mutableStateOf(
            if (prefs.getBoolean("is_verified", false)) "VERIFIED" else "NOT_STARTED"
        )
    }

    // Set up the verification listener
    DisposableEffect(Unit) {
        onSetVerificationListener {
            // When verification is complete, update the state
            verificationState = "VERIFIED"
            phoneNumber = prefs.getString("authorized_number", "") ?: ""
        }

        onDispose {
            onSetVerificationListener {}
        }
    }

    LaunchedEffect(verificationState) {
        if (verificationState == "VERIFIED") {
            phoneNumber = prefs.getString("authorized_number", "") ?: ""
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        when (verificationState) {
            "NOT_STARTED" -> {
                PhoneNumberInput(
                    phoneNumber = phoneNumber,
                    onPhoneNumberChange = { phoneNumber = it },
                    onSubmit = {
                        prefs.edit()
                            .putString("pending_number", phoneNumber)
                            .apply()
                        verificationState = "WAITING_FOR_SMS"
                    }
                )
            }
            "WAITING_FOR_SMS" -> {
                WaitingForVerification(
                    phoneNumber = phoneNumber,
                    onCancel = {
                        verificationState = "NOT_STARTED"
                        prefs.edit().remove("pending_number").apply()
                    }
                )
            }
            "VERIFIED" -> {
                VerifiedScreen(
                    phoneNumber = phoneNumber,
                    onReset = {
                        prefs.edit().clear().apply()
                        phoneNumber = ""
                        verificationState = "NOT_STARTED"
                    }
                )
            }
        }
    }
}

// Keep the rest of the Composable functions the same...
@Composable
fun PhoneNumberInput(
    phoneNumber: String,
    onPhoneNumberChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Anti-Theft Setup",
            style = MaterialTheme.typography.headlineMedium
        )

        Text(
            text = "Enter the phone number that will control this device",
            style = MaterialTheme.typography.bodyMedium
        )

        OutlinedTextField(
            value = phoneNumber,
            onValueChange = onPhoneNumberChange,
            label = { Text("Phone Number") },
            placeholder = { Text("+1234567890") },
            singleLine = true
        )

        Button(
            onClick = onSubmit,
            enabled = phoneNumber.isNotBlank()
        ) {
            Text("Start Verification")
        }
    }
}

@Composable
fun WaitingForVerification(
    phoneNumber: String,
    onCancel: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CircularProgressIndicator()

        Text(
            text = "Waiting for verification",
            style = MaterialTheme.typography.headlineSmall
        )

        Text(
            text = "Send 'CHECKING' from $phoneNumber to this device",
            style = MaterialTheme.typography.bodyMedium
        )

        Button(onClick = onCancel) {
            Text("Cancel")
        }
    }
}

@Composable
fun VerifiedScreen(
    phoneNumber: String,
    onReset: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "✓ Verified",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary
        )

        Text(
            text = "Authorized number: $phoneNumber",
            style = MaterialTheme.typography.bodyMedium
        )

        Text(
            text = "Commands:\n• Send 'LOCK' to lock the device",
            style = MaterialTheme.typography.bodySmall
        )

        Button(onClick = onReset) {
            Text("Reset")
        }
    }
}