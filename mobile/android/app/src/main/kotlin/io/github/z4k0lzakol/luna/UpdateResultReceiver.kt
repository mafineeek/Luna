package io.github.z4k0lzakol.luna

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

/**
 * Wynik cichej aktualizacji Luny (PackageInstaller). Po udanej instalacji system i tak zamyka Lunę; gdy Android
 * mimo wszystko wymaga potwierdzenia albo instalacja się nie udała, wynik czeka na Lunę (lib/update.dart pokaże
 * wtedy zwykłe „Zainstaluj”). Okno potwierdzenia nie jest otwierane samo, bo Luna jest wtedy w tle.
 */
class UpdateResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val result = when (status) {
            PackageInstaller.STATUS_SUCCESS -> "ok"
            PackageInstaller.STATUS_PENDING_USER_ACTION -> "needsUser"
            else -> "failed:" + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: status.toString())
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, result).apply()
    }

    companion object {
        private const val PREFS = "luna_update"
        private const val KEY = "quiet_result"

        /** Ostatni wynik (raz) – null, gdy nic nie czeka. */
        fun take(context: Context): String? {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val r = p.getString(KEY, null)
            if (r != null) p.edit().remove(KEY).apply()
            return r
        }
    }
}
