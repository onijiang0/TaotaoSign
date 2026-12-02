package com.mangi.taotaosign.service

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.util.Log
import io.github.libxposed.service.XposedProvider

/** Observes provider delivery while leaving binder processing to the original library. */
class DiagnosticXposedProvider : ContentProvider() {
    private val delegate = XposedProvider()

    override fun onCreate(): Boolean {
        Log.i("TTS-ServiceDiag", "provider created")
        return delegate.onCreate()
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val hasKey = try { extras?.containsKey("binder") == true } catch (_: Throwable) { false }
        val hasBinder = try { extras?.getBinder("binder") != null } catch (_: Throwable) { false }
        Log.i("TTS-ServiceDiag", "send_binder_method=${method == "SendBinder"}")
        Log.i("TTS-ServiceDiag", "binder_key_present=$hasKey")
        return ProviderCallTrace.run(hasBinder, { Log.i("TTS-ServiceDiag", it) }) {
            delegate.call(method, arg, extras)
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
