package app.winipdf

import android.content.Context
import android.content.Intent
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
                if (d != null) abrir(this, d, uri, true)
                else Toast.makeText(this, if (r.isFailure) "No se pudo leer el archivo" else "WiniPDF no reconoce este formato", Toast.LENGTH_LONG).show()
                finish()
            }
        }
    }

    companion object {
        /** [uri]: la que trae el permiso prestado, si el documento se abrió desde otra app. */
        fun abrir(c: Context, d: Documento, uri: Uri = d.uri, prestado: Boolean = false) = c.startActivity(
            Intent(c, d.formato.pantalla).putExtra("id", d.id).setData(uri).addFlags(if (prestado && uri.scheme == "content") Intent.FLAG_GRANT_READ_URI_PERMISSION else 0)
        )
    }
}
