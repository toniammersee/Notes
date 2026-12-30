package de.toniammersee.notes.data

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/** Google-Anmeldung; null = abgebrochen. */
suspend fun googleToken(act: Activity): String? = try {
    val c = CredentialManager.create(act).getCredential(act, GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(Cloud.GOOGLE_CLIENT).build()).build()).credential
    if (c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) GoogleIdTokenCredential.createFrom(c.data).idToken else throw CloudError("Google hat unerwartet geantwortet.")
} catch (e: GetCredentialCancellationException) { null
} catch (e: NoCredentialException) { throw CloudError("Google-Anmeldung ist für diese App noch nicht freigeschaltet (siehe README), oder auf dem Gerät fehlt ein Google-Konto. E-Mail und Passwort gehen immer.") }

/** QR-Code mit dem Google-Scanner lesen, ohne Kamera-Berechtigung. [done] bekommt null bei Abbruch. */
fun scanQr(act: Activity, fail: (String) -> Unit, done: (String?) -> Unit) {
    GmsBarcodeScanning.getClient(act, GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()).startScan()
        .addOnSuccessListener { done(it.rawValue) }.addOnCanceledListener { done(null) }.addOnFailureListener { fail("Der Scanner lässt sich gerade nicht öffnen. Versuch es in einer Minute noch einmal oder trag die Angaben von Hand ein.") }
}
