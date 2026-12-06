package org.fleetranger.rc

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * DJI Pilot 2's flight logs on this controller, and where each stands: the
 * upload service and the logs screen both read them from here.
 *
 * Android 10 lets the app read them as files, with the storage permission and
 * legacy storage: in DJI's usual places, and in folders a search found, as
 * in android-v0.5.1 (user's decision, 2026-12-06). Android 11 and later only
 * let it read another app's files in a folder someone chose in Android's
 * folder picker (user's decision, 2026-12-06), as documents.
 */
class FlightLogs(context: Context) {
    private val resolver: ContentResolver = context.contentResolver
    private val sync = SyncSettings(context)
    /**
     * Logs the server has, by name, size and modification time: uploaded, or
     * found there already. Only for the install the controller is paired with.
     */
    private val uploaded = context.getSharedPreferences("uploaded", Context.MODE_PRIVATE)
    /**
     * Folders a search found outside DJI's usual places, and whether it found
     * nothing. From Android 11 also a chosen folder the pilot hasn't confirmed.
     */
    private val searched = context.getSharedPreferences("log_folders", Context.MODE_PRIVATE)

    enum class State { Uploaded, Waiting, BeingWritten, BeforeSyncDate }

    /**
     * A log on the controller: a file, or a document in a chosen folder.
     * [id] tells logs apart; [open] reads it.
     */
    interface LogFile {
        val id: String
        val name: String
        val length: Long
        val lastModified: Long

        /** Fails with an IOException when it can't be read (any more). */
        fun open(): InputStream

        /** Its length when uploading, which may be later than when it was listed. */
        fun currentLength(): Long
    }

    /** A file, on Android 10: everything is read from it when asked, as in android-v0.5.1. */
    private class StoredFile(private val file: File) : LogFile {
        override val id: String get() = file.path
        override val name: String get() = file.name
        override val length get() = file.length()
        override val lastModified get() = file.lastModified()
        override fun open(): InputStream = file.inputStream()
        override fun currentLength() = file.length()
    }

    /** A document in the chosen folder, with its size and time as its folder listed them. */
    private inner class Document(
        private val uri: Uri,
        override val name: String,
        override val length: Long,
        override val lastModified: Long,
    ) : LogFile {
        override val id get() = uri.toString()

        override fun open(): InputStream {
            val stream = try {
                resolver.openInputStream(uri)
            } catch (error: SecurityException) {
                // The folder was changed meanwhile: no error, the next look reads the new one.
                throw IOException("$name may no longer be read", error)
            }
            return stream ?: throw IOException("$name can't be opened")
        }

        /** Asked again, as uploads may start long after the listing; the listed length if that fails. */
        override fun currentLength(): Long = try {
            resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_SIZE), null, null, null)?.use { rows ->
                if (rows.moveToFirst() && !rows.isNull(0)) rows.getLong(0) else null
            } ?: length
        } catch (_: Exception) {
            // Each provider fails its own way.
            length
        }
    }

    data class Log(val file: LogFile, val state: State)

    /**
     * Whether the app gets at the logs: [Found] a folder it can read;
     * [NotFound] none, as on a controller that never flew, or after DJI moved
     * it; [Unreadable] a folder it may not read, so logs won't come.
     */
    enum class Access { Found, NotFound, Unreadable }

    /**
     * See [check]: the access, whether a search found nothing, and the state of
     * each place looked in (folder names only, never log names).
     */
    data class Check(val access: Access, val searchedInVain: Boolean, val places: Map<String, String>)

    /** Every log, newest first. */
    fun all(now: Long = System.currentTimeMillis()): List<Log> {
        val logs: List<LogFile> = if (usesFolderPicker) {
            chosenTrees().flatMap { documents(it).orEmpty() }
        } else {
            folders().flatMap { folder ->
                folder.listFiles { file -> file.isFile && file.name.endsWith(".txt") }.orEmpty().map(::StoredFile)
            }
        }
        return logs
            .sortedByDescending { it.lastModified }
            .map { file ->
                val state = when {
                    uploaded.contains(key(file)) -> State.Uploaded
                    !sync.includes(file.lastModified) -> State.BeforeSyncDate
                    now - file.lastModified < SETTLE_MS -> State.BeingWritten
                    else -> State.Waiting
                }
                Log(file, state)
            }
    }

    fun markUploaded(key: String) = uploaded.edit().putBoolean(key, true).apply()

    /** Pairing (again) asks the server about every log: it may have some, all or none. */
    fun forgetUploaded() = uploaded.edit().clear().apply()

    /** Whether the app gets at the logs; for the notices and the error reports. */
    fun check(): Check {
        if (usesFolderPicker) {
            val places = chosenTrees().associate { tree ->
                label(tree) to if (documents(tree) == null) "can't be read" else "readable"
            }
            val access = when {
                places.containsValue("can't be read") -> Access.Unreadable
                places.isEmpty() -> Access.NotFound
                else -> Access.Found
            }
            return Check(access, searchedInVain = false, places)
        }
        val storage = Environment.getExternalStorageDirectory()
        val found = folders()
        val places = (DJI_ROOTS + remembered()).associateWith { place ->
            val folder = File(storage, place)
            when {
                !folder.exists() -> "missing"
                folder.listFiles() == null -> "can't be read"
                else -> "readable"
            }
        } + ("storage" to Environment.getExternalStorageState())
        val access = when {
            found.any { it.listFiles() == null } -> Access.Unreadable
            // A place it can't read matters only while no logs are found elsewhere.
            found.isEmpty() && places.containsValue("can't be read") -> Access.Unreadable
            found.isEmpty() -> Access.NotFound
            else -> Access.Found
        }
        if (access == Access.Found) searched.edit().remove("in_vain").apply()
        return Check(access, searched.getBoolean("in_vain", false), places)
    }

    /**
     * Searches the shared storage for a FlightRecord folder with DJI's logs,
     * when the usual places have none, and uses it from then on. Returns its
     * path on the shared storage; null if there's none. Blocks, for seconds.
     * Android 10 only: later versions don't let the app look.
     */
    fun search(): String? {
        if (usesFolderPicker) return null
        val storage = Environment.getExternalStorageDirectory()
        val folder = storage.walkTopDown()
            .maxDepth(SEARCH_DEPTH)
            .firstOrNull { it.isDirectory && it.name == "FlightRecord" && hasLogs(it) }
        if (folder == null) {
            searched.edit().putBoolean("in_vain", true).apply()
            return null
        }
        val path = folder.relativeTo(storage).path
        searched.edit()
            .putStringSet("folders", remembered() + path)
            .remove("in_vain")
            .apply()
        return path
    }

    private fun remembered(): Set<String> = searched.getStringSet("folders", null).orEmpty()

    /** The folder the logs are read from, from Android 11: its path to show; null without one. */
    fun folder(): String? = if (usesFolderPicker) chosenTrees().firstOrNull()?.let(::label) else null

    /** What [choose] found: the folder is in use, waits for the pilot's answer, or can't be read. */
    sealed interface Picked {
        /** In use: it has logs, or is DJI Pilot 2's own folder before the first flight (user's decision, 2026-12-06). */
        data object Fine : Picked

        /** Not in use until the pilot [keep]s it; [drop] forgets it (user's decision, 2026-12-06). */
        data class Empty(val id: String, val name: String) : Picked

        /** Not in use: Android or the folder's provider doesn't let the app read it. */
        data object Unreadable : Picked
    }

    /**
     * Reads the logs in this folder from now on, chosen in Android's folder
     * picker (Android 11 and later): its tree URI. Blocks while it looks
     * through the folder, so not for the main thread.
     */
    fun choose(tree: Uri): Picked {
        val id = tree.toString()
        // The folder in use again: nothing to ask or undo.
        if (chosenTrees().any { it.toString() == id }) return Picked.Fine
        // Choosing another folder answers an open question: that one isn't kept.
        searched.getString("unconfirmed_id", null)?.let { if (it != id) drop(it) }
        try {
            resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            return Picked.Unreadable
        }
        val logs = documents(tree)
        if (logs == null) {
            // The folder in use stays: this one would bring no logs.
            release(id)
            return Picked.Unreadable
        }
        // An empty FlightRecord is the right folder on a controller that hasn't flown yet.
        val name = lastPart(label(tree))
        if (logs.isEmpty() && name != "FlightRecord") {
            // Remembered until the pilot answers, so the question returns if the app stops first.
            searched.edit().putString("unconfirmed_id", id).putString("unconfirmed_name", name).apply()
            return Picked.Empty(id, name)
        }
        useOnly(id)
        return Picked.Fine
    }

    /** A folder without logs the pilot hasn't kept or dropped yet: the one place that knows. */
    fun unconfirmed(): Picked.Empty? {
        val id = searched.getString("unconfirmed_id", null) ?: return null
        return Picked.Empty(id, searched.getString("unconfirmed_name", null) ?: id)
    }

    /**
     * The pilot keeps the [unconfirmed] folder, in place of the one before.
     * Nothing happens for another folder, e.g. from a question answered
     * already; and the one before stays if this one can't be read any more.
     */
    fun keep(id: String) {
        if (id != searched.getString("unconfirmed_id", null)) return
        answered()
        if (chosenTrees().any { it.toString() == id }) useOnly(id)
    }

    /** The pilot doesn't keep the [unconfirmed] folder; nothing happens for another one. */
    fun drop(id: String) {
        if (id != searched.getString("unconfirmed_id", null)) return
        answered()
        release(id)
    }

    /** From Android 11 the app reads one folder (user's decision, 2026-12-06): this one. */
    private fun useOnly(id: String) {
        chosenTrees().map { it.toString() }.filter { it != id }.forEach(::release)
    }

    /** The pilot answered about the [unconfirmed] folder: kept or dropped. */
    private fun answered() {
        searched.edit().remove("unconfirmed_id").remove("unconfirmed_name").apply()
    }

    /** Gives back Android's grant to read a chosen folder. */
    private fun release(id: String) {
        try {
            resolver.releasePersistableUriPermission(Uri.parse(id), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // Already gone.
        }
    }

    /** Where the folder picker opens: DJI Pilot 2's log folder (user's request, 2026-12-06). */
    fun pickerStart(): Uri = sharedStorageDocument(DJI_PILOT_FOLDER)

    /**
     * Folders chosen in Android's folder picker that the app may still read,
     * except an [unconfirmed] one: that is in use only once the pilot keeps it.
     */
    private fun chosenTrees(): List<Uri> {
        val unconfirmed = searched.getString("unconfirmed_id", null)
        return resolver.persistedUriPermissions
            .filter { it.isReadPermission && it.uri.toString() != unconfirmed }
            .map { it.uri }
    }

    /**
     * A DJI flight log by its name: a chosen folder may hold other text files,
     * such as FlightTaskReplay's. Android 10 still takes every .txt file, as
     * before (user's decision, 2026-12-06).
     */
    private fun isFlightLog(name: String) = name.startsWith("DJIFlightRecord_") && name.endsWith(".txt")

    /**
     * The logs in a chosen folder, not in its subfolders, like the files on
     * Android 10; null if it can't be read, e.g. when it was deleted.
     */
    private fun documents(tree: Uri): List<LogFile>? {
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        return try {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(
                tree,
                DocumentsContract.getTreeDocumentId(tree),
            )
            resolver.query(children, columns, null, null, null)?.use { rows ->
                val logs = mutableListOf<LogFile>()
                while (rows.moveToNext()) {
                    val document = rows.getString(0) ?: continue
                    val name = rows.getString(1) ?: continue
                    if (rows.getString(4) == DocumentsContract.Document.MIME_TYPE_DIR || !isFlightLog(name)) continue
                    logs += Document(
                        DocumentsContract.buildDocumentUriUsingTree(tree, document),
                        name,
                        length = rows.getLong(2),
                        lastModified = rows.getLong(3),
                    )
                }
                logs
            }
        } catch (_: Exception) {
            // Each provider fails its own way (security, missing folder, bad URI).
            null
        }
    }

    /**
     * DJI Pilot 2 keeps its logs in a folder named FlightRecord: on the RC
     * Pro Enterprise in DJI/com.dji.industry.pilot on the shared storage;
     * the other places are from log viewers' and forums' guides.
     * Looking for the folder also finds it if a version moves it nearby;
     * folders a search found elsewhere count too.
     */
    private fun folders(): List<File> {
        val storage = Environment.getExternalStorageDirectory()
        val usual = DJI_ROOTS.map { File(storage, it) }
            .flatMap { root ->
                root.walkTopDown()
                    .maxDepth(4)
                    .filter { it.isDirectory && it.name == "FlightRecord" }
                    .toList()
            }
        return (usual + remembered().map { File(storage, it) }.filter { it.isDirectory }).distinct()
    }

    companion object {
        /** A log must be unchanged this long: DJI Pilot 2 may still be writing it. */
        const val SETTLE_MS = 3 * 60_000L

        /** How deep a search looks into the shared storage, my choice. */
        private const val SEARCH_DEPTH = 6

        /** From Android 11 the app reads logs only in a folder chosen in Android's folder picker. */
        val usesFolderPicker = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

        /** Whether the app may read logs: a folder chosen, or on Android 10 the storage permission. */
        fun mayRead(context: Context): Boolean =
            if (usesFolderPicker) {
                FlightLogs(context).chosenTrees().isNotEmpty()
            } else {
                context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) ==
                    PackageManager.PERMISSION_GRANTED
            }

        /** When [choose] finds a folder it can’t read. */
        const val CANT_READ_FOLDER = "FleetRanger can’t read that folder. Choose one on the controller’s own storage."

        /** When Android has no folder picker, as some builds may lack it. */
        const val NO_FOLDER_PICKER = "This controller has no folder picker."

        /** Where DJI Pilot 2 keeps its logs on the RC Pro Enterprise and the RC Plus 2. */
        private const val DJI_PILOT_FOLDER = "DJI/com.dji.industry.pilot/FlightRecord"

        /** Android's provider for the shared storage, whose documents the folder picker returns. */
        private const val STORAGE_PROVIDER = "com.android.externalstorage.documents"

        /** The shared storage's volume in that provider's document ids. */
        private const val PRIMARY = "primary:"

        private fun sharedStorageDocument(path: String): Uri =
            DocumentsContract.buildDocumentUri(STORAGE_PROVIDER, PRIMARY + path)

        /** A folder's own name from its [label]; the storage itself has none. */
        private fun lastPart(label: String) = label.substringAfterLast('/').ifEmpty { "Internal storage" }

        /** A chosen folder's path to show: on the shared storage without its volume, else the provider's id. */
        private fun label(tree: Uri): String {
            val id = try {
                DocumentsContract.getTreeDocumentId(tree)
            } catch (_: IllegalArgumentException) {
                return tree.toString()
            }
            return if (tree.authority == STORAGE_PROVIDER && id.startsWith(PRIMARY)) {
                id.removePrefix(PRIMARY).trim('/')
            } else {
                id
            }
        }

        /** Changes with the log, so a log that changes after its upload goes up again. */
        fun key(file: LogFile) = "${file.name}|${file.length}|${file.lastModified}"

        private fun hasLogs(folder: File) =
            folder.listFiles { file -> file.isFile && file.name.startsWith("DJIFlightRecord_") }
                ?.isNotEmpty() == true

        private val DJI_ROOTS = listOf(
            "DJI/com.dji.industry.pilot",
            "Android/data/com.dji.industry.pilot/files",
            // The older DJI Pilot, as on the Smart Controller Enterprise.
            "DJI/dji.pilot.pad",
            // DJI Fly, for consumer drones (not supported yet, user, 2026-11-20:
            // so the app needn't change if they are), in newer and older versions.
            "Android/data/dji.go.v5/files",
            "DJI/dji.go.v5",
        )
    }
}
