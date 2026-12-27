package app.winipdf

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.epub.EpubParser
import java.io.File

object Epub {
    /** Readium salta mucho dentro del ZIP: sobre un archivo propio es rápido, sobre un content:// no. */
    fun copiar(ctx: Context, uri: Uri, destino: File) {
        ParcelFileDescriptor.AutoCloseInputStream(Biblioteca.abrir(ctx, uri)).use { e -> destino.outputStream().use { e.copyTo(it) } }
    }

    suspend fun abrir(ctx: Context, f: File): Publication? {
        // El cliente HTTP es obligatorio en la API, pero la app no tiene permiso de internet.
        val asset = AssetRetriever(ctx.contentResolver, DefaultHttpClient()).retrieve(f).getOrElse { return null }
        return PublicationOpener(EpubParser()).open(asset, allowUserInteraction = false).getOrElse { null }
    }
}
