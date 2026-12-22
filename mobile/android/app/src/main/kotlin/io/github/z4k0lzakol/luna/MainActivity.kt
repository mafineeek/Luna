package io.github.z4k0lzakol.luna

import android.app.Activity
import android.app.DownloadManager
import android.app.KeyguardManager
import android.app.PictureInPictureParams
import android.app.role.RoleManager
import android.content.res.Configuration
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.util.Rational
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

/** Luna otwiera linki z innych aplikacji (Luna jako przeglądarka): adres trafia do Fluttera kanałem „luna/links”.
 *  Kanał „luna/update”: pobrany Luna-Android.apk trafia do systemowego okna instalacji (lib/update.dart).
 *  Kanał „luna/link”: połączone urządzenia (lib/link/) – wybór plików, zapis do Pobrane/Luna, „Udostępnij → Luna”,
 *  zgoda Wi-Fi na odbieranie ogłoszeń w sieci (multicast).
 *  Kanał „luna/system”: pobieranie plików (systemowy DownloadManager), udostępnianie, domyślna przeglądarka,
 *  obraz w obrazie dla filmów, ochrona prywatnych kart (bez podglądu w ostatnich aplikacjach, odblokowanie odciskiem). */
class MainActivity : FlutterActivity() {
    private var channel: MethodChannel? = null
    private var linkChannel: MethodChannel? = null
    private var pending: String? = null
    private var pendingShared: List<String>? = null
    private var sharedAsked = false
    private var pickResult: MethodChannel.Result? = null
    private var multicast: WifiManager.MulticastLock? = null
    private var systemChannel: MethodChannel? = null
    private var autoPip = false
    private var unlockResult: MethodChannel.Result? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        pending = linkOf(intent)
        val start = intent
        if (start?.action == Intent.ACTION_SEND || start?.action == Intent.ACTION_SEND_MULTIPLE) {
            Thread {   // kopiowanie dużych plików poza wątkiem interfejsu
                val files = sharedOf(start)
                runOnUiThread {
                    if (sharedAsked && !files.isNullOrEmpty()) linkChannel?.invokeMethod("sharedFiles", files) else pendingShared = files
                }
            }.start()
        }
        channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "luna/links").also {
            it.setMethodCallHandler { call, result ->
                if (call.method == "initialLink") {
                    result.success(pending)
                    pending = null
                } else {
                    result.notImplemented()
                }
            }
        }
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "luna/update").setMethodCallHandler { call, result ->
            if (call.method == "isWifi") return@setMethodCallHandler result.success(onWifi())
            if (call.method == "canQuiet") return@setMethodCallHandler result.success(canQuiet())
            if (call.method == "sdk") return@setMethodCallHandler result.success(Build.VERSION.SDK_INT)
            if (call.method == "quietResult") return@setMethodCallHandler result.success(UpdateResultReceiver.take(this))
            if (call.method == "allowInstalls") {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
                return@setMethodCallHandler result.success(true)
            }
            if (call.method == "installQuiet") {
                return@setMethodCallHandler try {
                    result.success(installQuiet(File(call.argument<String>("path")!!)))
                } catch (e: Exception) {
                    result.error("install", e.message, null)
                }
            }
            if (call.method != "install") return@setMethodCallHandler result.notImplemented()
            try {
                result.success(installApk(File(call.argument<String>("path")!!)))
            } catch (e: Exception) {
                result.error("install", e.message, null)
            }
        }
        configureSystem(flutterEngine)
        linkChannel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "luna/link").also {
            it.setMethodCallHandler { call, result ->
                try {
                    when (call.method) {
                        "multicast" -> { setMulticast(call.argument<Boolean>("on") == true); result.success(true) }
                        "pickFiles" -> pickFiles(result)
                        "saveToDownloads" -> result.success(saveToDownloads(File(call.argument<String>("path")!!),
                            call.argument<String>("name")!!))
                        "openSaved" -> { openSaved(call.argument<String>("uri")!!); result.success(true) }
                        "initialShared" -> { sharedAsked = true; result.success(pendingShared); pendingShared = null }
                        else -> result.notImplemented()
                    }
                } catch (e: Exception) {
                    result.error("link", e.message, null)
                }
            }
        }
    }

    private fun configureSystem(flutterEngine: FlutterEngine) {
        systemChannel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "luna/system").also {
            it.setMethodCallHandler { call, result ->
                try {
                    when (call.method) {
                        "download" -> result.success(download(call.argument<String>("url")!!, call.argument<String>("ua") ?: "",
                            call.argument<String>("disposition"), call.argument<String>("mime"), call.argument<String>("name")))
                        "downloads" -> result.success(downloads(call.argument<List<Number>>("ids")!!.map { n -> n.toLong() }))
                        "openDownload" -> result.success(openDownload(call.argument<Number>("id")!!.toLong()))
                        "removeDownload" -> {
                            (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).remove(call.argument<Number>("id")!!.toLong())
                            result.success(true)
                        }
                        "share" -> { share(call.argument<String>("text")!!, call.argument<String>("title")); result.success(true) }
                        "isDefaultBrowser" -> result.success(isDefaultBrowser())
                        "askDefaultBrowser" -> { askDefaultBrowser(); result.success(true) }
                        "online" -> result.success(online())
                        "secure" -> {
                            if (call.argument<Boolean>("on") == true) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                            else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                            result.success(true)
                        }
                        "autoPip" -> { setAutoPip(call.argument<Boolean>("on") == true); result.success(true) }
                        "canUnlock" -> result.success(canUnlock())
                        "unlock" -> unlock(call.argument<String>("title") ?: "Luna", result)
                        else -> result.notImplemented()
                    }
                } catch (e: Exception) {
                    result.error("system", e.message, null)
                }
            }
        }
    }

    // --- pobieranie: systemowy menedżer pobierania (postęp w powiadomieniu, pliki w Pobrane/Luna) ---
    private fun download(url: String, ua: String, disposition: String?, mime: String?, name: String?): Map<String, Any> {
        var file = (name?.takeIf { it.isNotBlank() } ?: URLUtil.guessFileName(url, disposition, mime))
            .replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "plik" }
        if (file.length > 120) file = file.takeLast(120)
        val type = mime?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"
        val req = DownloadManager.Request(Uri.parse(url)).apply {
            setTitle(file)
            setMimeType(type)
            CookieManager.getInstance().getCookie(url)?.let { c -> addRequestHeader("Cookie", c) }
            if (ua.isNotEmpty()) addRequestHeader("User-Agent", ua)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Luna/$file")
            else setDestinationInExternalFilesDir(this@MainActivity, Environment.DIRECTORY_DOWNLOADS, file)
        }
        val id = (getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
        return mapOf("id" to id, "name" to file)
    }

    private fun downloads(ids: List<Long>): List<Map<String, Any?>> {
        if (ids.isEmpty()) return emptyList()
        val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val out = mutableListOf<Map<String, Any?>>()
        dm.query(DownloadManager.Query().setFilterById(*ids.toLongArray()))?.use { c ->
            while (c.moveToNext()) {
                val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                out.add(mapOf(
                    "id" to c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)),
                    "name" to c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)),
                    "done" to c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                    "total" to c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                    "status" to when (status) {
                        DownloadManager.STATUS_SUCCESSFUL -> "ok"
                        DownloadManager.STATUS_FAILED -> "failed"
                        DownloadManager.STATUS_PAUSED -> "paused"
                        else -> "running"
                    },
                ))
            }
        }
        return out
    }

    private fun openDownload(id: Long): Boolean {
        val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri = dm.getUriForDownloadedFile(id) ?: return false
        startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, dm.getMimeTypeForDownloadedFile(id) ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        return true
    }

    private fun share(text: String, title: String?) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (!title.isNullOrBlank()) putExtra(Intent.EXTRA_SUBJECT, title)
        }
        startActivity(Intent.createChooser(send, null))
    }

    // --- domyślna przeglądarka ---
    private fun isDefaultBrowser(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER)) return rm.isRoleHeld(RoleManager.ROLE_BROWSER)
        }
        val info = packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")), 0)
        return info?.activityInfo?.packageName == packageName
    }

    @Suppress("DEPRECATION")
    private fun askDefaultBrowser() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER) && !rm.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER), ROLE)
                return
            }
        }
        startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
    }

    private fun online(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // --- obraz w obrazie: gdy na stronie gra film, wyjście z Luny zmniejsza go do okienka ---
    private fun pipParams(): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val b = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) b.setAutoEnterEnabled(autoPip).setSeamlessResizeEnabled(false)
        return b.build()
    }

    private fun setAutoPip(on: Boolean) {
        if (autoPip == on) return
        autoPip = on
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) pipParams()?.let { setPictureInPictureParams(it) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Android 12+: okienko włącza się samo (setAutoEnterEnabled); starsze – tutaj, przy wyjściu z Luny
        if (autoPip && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            try { pipParams()?.let { enterPictureInPictureMode(it) } } catch (_: Exception) {}
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        systemChannel?.invokeMethod("pip", isInPictureInPictureMode)
    }

    // --- odblokowanie prywatnych kart: odcisk palca, twarz albo blokada ekranu telefonu ---
    private fun canUnlock(): Boolean = (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isDeviceSecure

    @Suppress("DEPRECATION")
    private fun unlock(title: String, result: MethodChannel.Result) {
        if (!canUnlock()) return result.success(true)
        unlockResult?.success(false)
        unlockResult = result
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricPrompt.Builder(this).setTitle(title)
                .setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build().authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) = unlocked(true)
                    override fun onAuthenticationError(code: Int, msg: CharSequence?) = unlocked(false)
                })
        } else {
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            val i = km.createConfirmDeviceCredentialIntent(title, null) ?: return unlocked(true)
            startActivityForResult(i, UNLOCK)
        }
    }

    private fun unlocked(ok: Boolean) {
        val r = unlockResult ?: return
        unlockResult = null
        r.success(ok)
    }

    /** "settings" – Android wymaga zgody na instalowanie aplikacji z Luny (otwiera jej ustawienie), "ok" – okno instalacji. */
    private fun installApk(apk: File): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return "settings"
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.aktualizacje", apk)
        startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        return "ok"
    }

    /** Android 12+: Luna może zaktualizować samą siebie bez okna instalacji (wymaga jednorazowej zgody na instalowanie aplikacji). */
    private fun canQuiet(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && packageManager.canRequestPackageInstalls()

    /** Cicha aktualizacja (PackageInstaller, USER_ACTION_NOT_REQUIRED). Po instalacji system zamyka Lunę – wołane, gdy
     *  użytkownik wyszedł z Luny; karty wracają przy następnym otwarciu. Wynik trafia do UpdateResultReceiver. */
    private fun installQuiet(apk: File): String {
        if (!canQuiet()) return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "permission" else "unsupported"
        val installer = packageManager.packageInstaller
        val params = android.content.pm.PackageInstaller.SessionParams(android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(packageName)
            setRequireUserAction(android.content.pm.PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            if (Build.VERSION.SDK_INT >= 34) setPackageSource(android.content.pm.PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("Luna.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(this, UpdateResultReceiver::class.java).setPackage(packageName)
            val pi = android.app.PendingIntent.getBroadcast(this, id, intent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_MUTABLE)
            session.commit(pi.intentSender)
        }
        return "ok"
    }

    /** Sieć bez limitu danych (Wi-Fi, Ethernet) – aktualizacje pobierane w tle tylko wtedy (domyślnie). */
    private fun onWifi(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    // --- połączone urządzenia ---
    private fun setMulticast(on: Boolean) {
        if (on) {
            if (multicast == null) {
                val wifi = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                multicast = wifi.createMulticastLock("luna-link").apply { setReferenceCounted(false) }
            }
            multicast?.acquire()
        } else {
            multicast?.let { if (it.isHeld) it.release() }
        }
    }

    private fun pickFiles(result: MethodChannel.Result) {
        pickResult?.success(null)
        pickResult = result
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }, PICK)
    }

    @Deprecated("FlutterActivity nie ma jeszcze Activity Result API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == UNLOCK) return unlocked(resultCode == Activity.RESULT_OK)
        if (requestCode == ROLE) { systemChannel?.invokeMethod("defaultBrowser", isDefaultBrowser()); return }
        if (requestCode != PICK) return
        val r = pickResult ?: return
        pickResult = null
        if (resultCode != Activity.RESULT_OK || data == null) return r.success(emptyList<String>())
        val uris = mutableListOf<Uri>()
        data.clipData?.let { c -> for (i in 0 until c.itemCount) uris.add(c.getItemAt(i).uri) }
        if (uris.isEmpty()) data.data?.let { uris.add(it) }
        Thread {
            val paths = try { copyToCache(uris) } catch (e: Exception) { emptyList() }
            runOnUiThread { r.success(paths) }
        }.start()
    }

    /** Kopia wybranych / udostępnionych plików do pamięci podręcznej Luny – pod oryginalną nazwą, bez zmian w treści. */
    private fun copyToCache(uris: List<Uri>): List<String> {
        val dir = File(cacheDir, "wyslij/${System.currentTimeMillis()}").apply { mkdirs() }
        return uris.mapNotNull { uri ->
            val name = displayName(uri).takeUnless { it == "." || it == ".." } ?: "plik"
            // dwa pliki o tej samej nazwie (np. image.jpg z komunikatora) nie mogą się nadpisać
            var dest = File(dir, name)
            var i = 2
            while (dest.exists()) {
                val ext = if ('.' in name) "." + name.substringAfterLast('.') else ""
                dest = File(dir, name.substringBeforeLast('.') + " ($i)" + ext)
                i++
            }
            contentResolver.openInputStream(uri)?.use { input -> dest.outputStream().use { input.copyTo(it, 1 shl 20) } } ?: return@mapNotNull null
            dest.absolutePath
        }
    }

    private fun displayName(uri: Uri): String {
        var name: String? = null
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) name = c.getString(0)
            }
        } catch (_: Exception) {}
        val n = (name ?: uri.lastPathSegment ?: "plik").substringAfterLast('/').replace(Regex("[\\\\:*?\"<>|]"), "_").trim()
        return n.ifEmpty { "plik" }
    }

    /** Odebrany plik → Pobrane/Luna (MediaStore, Android 10+) albo folder Pobrane aplikacji (starsze). Zwraca adres pliku. */
    private fun saveToDownloads(src: File, name: String): String {
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Luna")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("nie udało się zapisać w Pobranych")
            contentResolver.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out, 1 shl 20) } }
            contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            src.delete()
            return uri.toString()
        }
        val dir = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "Luna").apply { mkdirs() }
        var dest = File(dir, name)
        var i = 2
        while (dest.exists()) {
            dest = File(dir, name.substringBeforeLast('.') + " ($i)" + (if ('.' in name) "." + name.substringAfterLast('.') else ""))
            i++
        }
        src.copyTo(dest)
        src.delete()
        return Uri.fromFile(dest).toString()
    }

    private fun openSaved(s: String) {
        var uri = Uri.parse(s)
        if (uri.scheme == "file") uri = FileProvider.getUriForFile(this, "$packageName.aktualizacje", File(uri.path!!))
        startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, contentResolver.getType(uri) ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    /** „Udostępnij → Luna” z galerii albo menedżera plików: pliki do wysłania na połączone urządzenie. */
    private fun sharedOf(i: Intent?): List<String>? {
        val uris = when (i?.action) {
            Intent.ACTION_SEND -> listOfNotNull(streamOf(i))
            Intent.ACTION_SEND_MULTIPLE -> streamsOf(i)
            else -> return null
        }
        if (uris.isEmpty()) return null
        return try { copyToCache(uris) } catch (e: Exception) { null }
    }

    @Suppress("DEPRECATION")
    private fun streamOf(i: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streamsOf(i: Intent): List<Uri> =
        (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)) ?: emptyList()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        linkOf(intent)?.let { channel?.invokeMethod("openLink", it) }
        if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SEND_MULTIPLE) {
            Thread {
                val files = sharedOf(intent)
                if (!files.isNullOrEmpty()) runOnUiThread { linkChannel?.invokeMethod("sharedFiles", files) }
            }.start()
        }
    }

    private fun linkOf(i: Intent?): String? {
        if (i?.action != Intent.ACTION_VIEW) return null
        val s = i.dataString ?: return null
        return if (s.startsWith("http://") || s.startsWith("https://")) s else null
    }

    companion object {
        private const val PICK = 4711
        private const val UNLOCK = 4712
        private const val ROLE = 4713
    }
}
