package com.diwa.rfidattendance

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.diwa.rfidattendance.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: SharedPreferences
    private var nfcAdapter: NfcAdapter? = null
    private val httpClient = OkHttpClient()

    companion object {
        private const val PREFS_NAME = "rfid_attendance_prefs"
        private const val KEY_SERVER_URL = "server_url"
        // Default matches a typical local endpoint your browser page could poll,
        // e.g. a small Flask/Node server sitting next to your existing RC522 bridge.
        private const val DEFAULT_URL = "http://192.168.1.100:5000/attendance/scan"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        nfcAdapter = NfcAdapter.getDefaultAdapter(this)

        val savedUrl = prefs.getString(KEY_SERVER_URL, DEFAULT_URL)
        binding.serverUrlInput.setText(savedUrl)

        binding.saveUrlButton.setOnClickListener {
            val url = binding.serverUrlInput.text.toString().trim()
            prefs.edit().putString(KEY_SERVER_URL, url).apply()
            setStatus("Server URL saved: $url", isError = false)
        }

        if (nfcAdapter == null) {
            setStatus("This device has no NFC hardware.", isError = true)
            binding.saveUrlButton.isEnabled = false
        } else if (nfcAdapter?.isEnabled == false) {
            setStatus("NFC is off. Enable it in system settings, then reopen this app.", isError = true)
        } else {
            setStatus("Ready. Tap a card against the back of the phone.", isError = false)
        }

        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        nfcAdapter?.let { adapter ->
            val intent = Intent(this, javaClass).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PendingIntent.FLAG_MUTABLE
            } else {
                0
            }
            val pendingIntent = PendingIntent.getActivity(this, 0, intent, flags)
            // Enable foreground dispatch so taps are captured while this screen is open,
            // without needing to register every possible tech type separately.
            adapter.enableForegroundDispatch(this, pendingIntent, null, null)
        }
    }

    override fun onPause() {
        super.onPause()
        nfcAdapter?.disableForegroundDispatch(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        val action = intent.action ?: return
        if (action == NfcAdapter.ACTION_TAG_DISCOVERED ||
            action == NfcAdapter.ACTION_TECH_DISCOVERED ||
            action == NfcAdapter.ACTION_NDEF_DISCOVERED
        ) {
            val tag: Tag? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
            }
            tag?.let { onTagRead(it) }
        }
    }

    private fun onTagRead(tag: Tag) {
        val uidBytes = tag.id
        val uidHex = uidBytes.joinToString("") { String.format("%02X", it) }
        val uidColonHex = uidBytes.joinToString(":") { String.format("%02X", it) }

        setStatus("Tag read: $uidColonHex\nSending...", isError = false)
        binding.lastUidText.text = uidColonHex

        sendToServer(uidHex, uidColonHex)
    }

    private fun sendToServer(uidHex: String, uidColonHex: String) {
        val url = prefs.getString(KEY_SERVER_URL, DEFAULT_URL) ?: DEFAULT_URL
        if (url.isBlank()) {
            setStatus("No server URL set. Enter one above and tap Save.", isError = true)
            return
        }

        val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date())

        // Payload mirrors what a serial-based RC522 bridge would typically send:
        // a plain UID string plus a timestamp and a "source" tag so your backend
        // can tell phone-taps apart from the fixed reader if needed.
        val json = JSONObject().apply {
            put("uid", uidHex)
            put("uid_formatted", uidColonHex)
            put("timestamp", timestamp)
            put("source", "android_nfc")
        }

        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val body = json.toString().toRequestBody("application/json".toMediaType())
                    val request = Request.Builder().url(url).post(body).build()
                    httpClient.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            Result.success(response.code)
                        } else {
                            Result.failure(IOException("Server returned ${response.code}"))
                        }
                    }
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }

            result.onSuccess { code ->
                setStatus("Sent OK ($code): $uidColonHex", isError = false)
            }.onFailure { err ->
                setStatus("Send failed: ${err.message}\nUID was: $uidColonHex", isError = true)
            }
        }
    }

    private fun setStatus(message: String, isError: Boolean) {
        binding.statusText.text = message
        binding.statusText.setTextColor(
            if (isError) 0xFFCC3333.toInt() else 0xFF2E7D32.toInt()
        )
        binding.statusText.visibility = View.VISIBLE
    }
}
