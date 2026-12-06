package com.dskilushang.bpmdskstudio.diagnostics

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Persistent, app-private diagnostic journal.
 * Reports are displayed in-app and copied directly to the device clipboard as text.
 */
object DiagnosticJournal {
    private const val MAX_BYTES = 512 * 1024L
    private var journalFile: File? = null
    private var uncaughtHandlerInstalled = false

    @Synchronized
    fun initialize(context: Context) {
        if (!uncaughtHandlerInstalled) {
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                write("FATAL", "Exception non interceptée sur ${thread.name}: ${error.stackTraceToString()}")
                previousHandler?.uncaughtException(thread, error)
            }
            uncaughtHandlerInstalled = true
        }
        val directory = File(context.applicationContext.filesDir, "diagnostics")
        if (!directory.exists()) directory.mkdirs()
        journalFile = File(directory, "bpm-dsk-studio.log")
        write("INFO", "Journal initialisé · ${android.os.Build.MODEL} · Android ${android.os.Build.VERSION.RELEASE}")
    }

    @Synchronized
    fun write(level: String, message: String) {
        val file = journalFile ?: return
        runCatching {
            if (file.exists() && file.length() > MAX_BYTES) {
                val previous = file.readLines(Charsets.UTF_8).takeLast(2500)
                file.writeText(previous.joinToString("\n", postfix = "\n"), Charsets.UTF_8)
            }
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            val safeMessage = message.replace('\n', ' ').replace('\r', ' ')
            file.appendText("$timestamp [${level.uppercase(Locale.ROOT)}] $safeMessage\n", Charsets.UTF_8)
        }
    }

    @Synchronized
    fun read(): String = runCatching {
        journalFile?.takeIf { it.exists() }?.readText(Charsets.UTF_8)
            ?: "Aucun journal disponible."
    }.getOrElse { "Lecture du journal impossible : ${it.message}" }

    @Synchronized
    fun clear() {
        runCatching {
            journalFile?.writeText("", Charsets.UTF_8)
            write("INFO", "Journal effacé par l'utilisateur.")
        }
    }
}
