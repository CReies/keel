package io.creies.keel.proof

import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlin.concurrent.thread

/** Only in the test build: what the edition without a server needs from the phone, measured on a real one. */
class ProofActivity : ComponentActivity() {
    private val said by lazy { TextView(this).apply { textSize = 16f; setTextIsSelectable(true) } }

    private val consent = registerForActivityResult(StartIntentSenderForResult()) { r ->
        runCatching { Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(r.data) }
            .onSuccess { use(it, "con pantalla de Google") }
            .onFailure { say("Google: $it") }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setPadding(48, 48, 48, 48)
            addView(button("1. Medir Keel dentro del celular") { measure() })
            addView(Button(context).apply { text = "2. Probar Google Drive"; setOnClickListener { authorize() } })
            addView(said)
        }
        setContentView(ScrollView(this).apply { addView(page) })
        // In the emulator there is nobody to press.
        if (intent.hasExtra("measure")) inBackground(::measure)
    }

    private fun measure() = measureNative(filesDir.resolve("proof"))

    private fun button(name: String, work: () -> String) = Button(this).apply {
        text = name
        setOnClickListener { inBackground(work) }
    }

    private fun inBackground(work: () -> String) {
        say("Un momento…")
        thread { say(runCatching(work).getOrElse { "Falló: $it" }) }
    }

    private fun say(text: String) {
        Log.i("KeelProof", text)
        runOnUiThread { said.append("$text\n\n") }
    }

    private fun authorize() {
        val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.appdata"))).build()
        // Without the activity, as the background work will ask for it.
        Identity.getAuthorizationClient(applicationContext).authorize(request)
            .addOnSuccessListener { r ->
                val pending = r.pendingIntent
                if (r.hasResolution() && pending != null) consent.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                else use(r, "sin preguntar nada")
            }
            .addOnFailureListener { say("Google: $it") }
    }

    private fun use(r: AuthorizationResult, how: String) {
        val token = r.accessToken ?: return say("Google no dio permiso")
        say("Permiso $how")
        inBackground { measureDrive(token) }
    }
}
