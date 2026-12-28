package app.winipdf

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

/** Puerta de "Abrir con": reconoce el archivo y manda a su lector. */
class AbrirActivity : AppCompatActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val uri = intent.data ?: return finish()
        thread {
            val r = runCatching { Biblioteca.de(this).registrar(uri) }
            runOnUiThread {
                val d = r.getOrNull()
                if (d != null) abrir(this, d, if (d.uri.scheme == "file") d.uri else uri, true)
                else Toast.makeText(this, if (r.isFailure) "No se pudo leer el archivo" else "WiniPDF no reconoce este formato", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    companion object {
        /** Solo se puede pasar lo que nos dieron: ofrecer escritura sin tenerla es un error. */
        private fun permisos(c: Context, uri: Uri) = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            if (c.checkCallingOrSelfUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) == PackageManager.PERMISSION_GRANTED) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0

        /** [uri]: la que trae el permiso prestado, si el documento se abrió desde otra app. */
        fun abrir(c: Context, d: Documento, uri: Uri = d.uri, prestado: Boolean = false, extra: Intent.() -> Unit = {}) = c.startActivity(
            Intent(c, d.formato.pantalla).putExtra("id", d.id).setData(uri).addFlags(if (prestado && uri.scheme == "content") permisos(c, uri) else 0).apply(extra)
        )
    }
}
