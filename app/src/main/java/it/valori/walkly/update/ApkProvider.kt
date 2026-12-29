package it.valori.walkly.update

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/** Dà all'installatore di Android l'APK scaricato: un solo file, in sola lettura, solo a chi Walkly lo permette. Come in Voltly. */
class ApkProvider : ContentProvider() {
    companion object {
        const val MIME = "application/vnd.android.package-archive"
        private const val NAME = "Walkly-update.apk"

        fun file(c: Context) = File(File(c.cacheDir, "updates"), NAME)

        fun uri(c: Context): Uri = Uri.Builder().scheme("content").authority(c.packageName + ".apk").appendPath(NAME).build()
    }

    override fun onCreate() = true

    private fun target(uri: Uri): File =
        context?.takeIf { uri.pathSegments == listOf(NAME) }?.let(::file)?.takeIf { it.isFile } ?: throw FileNotFoundException()

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException()
        return ParcelFileDescriptor.open(target(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, sort: String?): Cursor? {
        val f = try { target(uri) } catch (e: FileNotFoundException) { return null }
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns, 1).apply {
            addRow(columns.map { if (it == OpenableColumns.DISPLAY_NAME) NAME else if (it == OpenableColumns.SIZE) f.length() else null })
        }
    }

    override fun getType(uri: Uri) = MIME
    override fun insert(uri: Uri, values: ContentValues?) = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = throw UnsupportedOperationException()
}
