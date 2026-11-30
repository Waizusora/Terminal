package com.waizusora.terminal

import android.app.Activity
import android.content.Intent
import android.net.Uri
import java.io.File

/** Private userspace root, normally /data/user/0/<package>/files (legacy alias /data/data/<package>/files). */
class TerminalStorage(private val activity: Activity) {
    val root: File = activity.filesDir
    val bin = directory("bin")
    val lib = directory("lib")
    val lib64 = directory("lib64")
    val usr = directory("usr")
    val etc = directory("etc")
    val home = directory("home")
    val tmp = directory("tmp")
    val varDir = directory("var")
    val opt = directory("opt")
    val share = directory("share")

    private fun directory(name: String): File =
        File(root, name).apply { check(isDirectory || mkdirs()) { "Cannot create $absolutePath" } }

    fun beginMicroSdSelection(requestCode: Int) {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
        }
        activity.startActivityForResult(intent, requestCode)
    }

    fun persistMicroSdGrant(resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK) return
        val uri: Uri = data?.data ?: return
        val flags =
            (if (data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            } else {
                0
            }) or
            (if (data.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0) {
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            } else {
                0
            })
        if (flags == 0) return
        activity.contentResolver.takePersistableUriPermission(uri, flags)
        activity.getSharedPreferences(PREFERENCES, Activity.MODE_PRIVATE)
            .edit().putString(KEY_MICRO_SD_TREE, uri.toString()).apply()
    }

    fun microSdRoot(): Uri? {
        val value = activity.getSharedPreferences(PREFERENCES, Activity.MODE_PRIVATE)
            .getString(KEY_MICRO_SD_TREE, null) ?: return null
        return runCatching { Uri.parse(value) }.getOrNull()
    }

    companion object {
        const val REQUEST_MICRO_SD = 0x544D
        private const val PREFERENCES = "terminal_storage"
        private const val KEY_MICRO_SD_TREE = "micro_sd_tree_uri"
    }
}
