package app.winipdf

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.Executors

/** La biblioteca: recientes arriba y todo lo demás en cuadrícula. */
class MainActivity : AppCompatActivity() {
    private val base by lazy { Biblioteca.de(this) }
    private val hilo = Executors.newSingleThreadExecutor()
    private val rastreo = Executors.newSingleThreadExecutor() // aparte: una carpeta grande no debe frenar lo demás
    private lateinit var lista: RecyclerView
    private lateinit var buscador: EditText
    private lateinit var titulo: TextView
    private lateinit var vacio: LinearLayout
    private lateinit var filtros: LinearLayout
    private var filtro: Formato? = null
    private var todos = emptyList<Documento>()
    private var recientes = emptyList<Documento>()

    private val pedirArchivo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) abrirNuevo(u) }
    private val pedirCarpeta = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u ->
        if (u != null) { runCatching { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }; escanear(true) }
    }

    private val pedirLectura = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private var veiaTodo = false

    private fun pedirTodo() {
        if (Build.VERSION.SDK_INT < 30) return pedirLectura.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        // Android solo deja darlo desde su propia pantalla de ajustes.
        runCatching { startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) }
            .onFailure { runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } }
    }

    /** Se ofrece una sola vez; después queda en el menú. */
    private fun ofrecerTodo() {
        val a = App.ajustes(this); if (veiaTodo || a.getBoolean("ofrecido", false)) return
        a.edit().putBoolean("ofrecido", true).apply()
        AlertDialog.Builder(this).setTitle("¿Busco en todo el teléfono?")
            .setMessage("WiniPDF puede encontrar solo tus PDF, EPUB y cómics. Android te pedirá activar el acceso a todos los archivos. WiniPDF solo los lee, y no tiene permiso de internet.")
            .setPositiveButton("Permitir") { _, _ -> pedirTodo() }.setNegativeButton("Ahora no", null).show()
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val barra = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(4), dp(4), dp(4)) }
        titulo = texto("WiniPDF", 24f, negrita = true)
        buscador = EditText(this).apply {
            hint = "Buscar por nombre"; setSingleLine(); visibility = View.GONE; background = null
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH; doAfterTextChanged { pintar() }
        }
        barra.addView(titulo, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); barra.addView(buscador, LinearLayout.LayoutParams(0, dp(48), 1f))
        barra.addView(icono(R.drawable.ic_buscar, "Buscar") { buscar(buscador.visibility != View.VISIBLE) })
        barra.addView(icono(R.drawable.ic_abrir, "Abrir archivo") { elegirArchivo() })
        barra.addView(icono(R.drawable.ic_mas, "Más") { v -> PopupMenu(this, v).apply {
            if (!base.veTodo()) menu.add("Buscar en todo el teléfono").setOnMenuItemClickListener { pedirTodo(); true }
            menu.add("Agregar carpeta").setOnMenuItemClickListener { pedirCarpeta.launch(null); true }
            if (base.veTodo() || base.carpetas().isNotEmpty()) menu.add("Buscar archivos nuevos").setOnMenuItemClickListener { escanear(true); true }
            if (base.carpetas().isNotEmpty()) menu.add("Quitar carpeta").setOnMenuItemClickListener { quitarCarpeta(); true }
            menu.add("Tema").setOnMenuItemClickListener { App.elegirTema(this@MainActivity); true }
            menu.add("Acerca de").setOnMenuItemClickListener { acercaDe(); true }
        }.show() })
        col.addView(barra)

        filtros = LinearLayout(this).apply { setPadding(dp(16), 0, dp(16), dp(8)) }
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(filtros) })

        lista = RecyclerView(this).apply { clipToPadding = false; setPadding(dp(10), 0, dp(10), dp(24)); adapter = cuadricula; itemAnimator = null }
        val caja = FrameLayout(this).apply { addView(lista, MATCH_PARENT, MATCH_PARENT) }
        vacio = LinearLayout(this).apply {
            visibility = View.GONE
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(32), 0, dp(32), dp(48))
            addView(texto("Aquí van tus documentos", 20f, negrita = true).apply { gravity = Gravity.CENTER })
            addView(texto("PDF, EPUB y cómics CBR o CBZ. WiniPDF puede buscarlos en todo el teléfono o solo en la carpeta que elijas.", 15f, R.color.texto2).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(20)) })
            addView(boton("Buscar en el teléfono", true) { if (base.veTodo()) escanear(true) else pedirTodo() }, dp(220), dp(48))
            addView(boton("Elegir carpeta", false) { pedirCarpeta.launch(null) }, LinearLayout.LayoutParams(dp(220), dp(48)).apply { topMargin = dp(10) })
            addView(boton("Abrir un archivo", false) { elegirArchivo() }, LinearLayout.LayoutParams(dp(220), dp(48)).apply { topMargin = dp(10) })
        }
        caja.addView(vacio, MATCH_PARENT, MATCH_PARENT)
        col.addView(caja, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(col)

        ViewCompat.setOnApplyWindowInsetsListener(col) { _, i ->
            val s = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            col.setPadding(s.left, s.top, s.right, 0); lista.setPadding(dp(10), 0, dp(10), dp(24) + s.bottom); i
        }
        lista.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ -> if (r - l != or - ol) lista.post { columnas(r - l) } }
        columnas(resources.displayMetrics.widthPixels)
        onBackPressedDispatcher.addCallback(this, atras)
        veiaTodo = base.veTodo()
        if (b == null) { escanear(false); ofrecerTodo() }
    }

    private val atras = object : OnBackPressedCallback(false) { override fun handleOnBackPressed() = buscar(false) }

    private fun columnas(ancho: Int) {
        val n = maxOf(3, (ancho - dp(20)) / dp(124))
        lista.layoutManager = GridLayoutManager(this, n).apply { spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() { override fun getSpanSize(p: Int) = if (filas.getOrNull(p) is Documento) 1 else n } }
    }

    override fun onStart() {
        super.onStart(); cargar()
        val ve = base.veTodo(); if (ve && !veiaTodo) { aviso("Buscando documentos en el teléfono…"); escanear(true) }; veiaTodo = ve
    }
    override fun onDestroy() { super.onDestroy(); hilo.shutdown(); rastreo.shutdown() }

    private fun cargar() = hilo.execute {
        val t = base.todos(); val r = base.recientes()
        runOnUiThread { todos = t; recientes = r; pintar() }
    }

    private fun escanear(avisar: Boolean) = rastreo.execute {
        val antes = base.todos().size
        runCatching { base.escanear { val t = base.todos(); val r = base.recientes(); runOnUiThread { todos = t; recientes = r; pintar() } } }
        if (avisar) { val n = base.todos().size - antes; runOnUiThread { aviso(if (n > 0) "$n documentos nuevos" else "No encontré documentos nuevos") } }
    }

    private fun elegirArchivo() = pedirArchivo.launch(arrayOf("*/*")) // muchos exploradores no saben qué tipo es un .cbr

    private fun abrirNuevo(u: Uri) = hilo.execute {
        val r = runCatching { base.registrar(u) }
        runOnUiThread { r.getOrNull()?.let { AbrirActivity.abrir(this, it) } ?: aviso(if (r.isFailure) "No se pudo leer el archivo" else "WiniPDF no reconoce este formato") }
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun buscar(si: Boolean) {
        buscador.visibility = if (si) View.VISIBLE else View.GONE; titulo.visibility = if (si) View.GONE else View.VISIBLE; atras.isEnabled = si
        val teclado = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        if (si) { buscador.requestFocus(); teclado.showSoftInput(buscador, 0) } else { buscador.text.clear(); teclado.hideSoftInputFromWindow(buscador.windowToken, 0) }
        pintar()
    }

    private fun boton(t: String, lleno: Boolean, tocar: () -> Unit) = texto(t, 15f, if (lleno) R.color.sobre_boton else R.color.texto, true).apply {
        gravity = Gravity.CENTER; background = tocable(getColor(if (lleno) R.color.boton else R.color.panel), dp(24)); setOnClickListener { tocar() }
    }

    private fun quitarCarpeta() {
        val c = base.carpetas()
        AlertDialog.Builder(this).setTitle("Dejar de mostrar una carpeta").setItems(c.map { (it.lastPathSegment ?: "").substringAfter(':').ifEmpty { "Almacenamiento" } }.toTypedArray()) { _, i ->
            hilo.execute { base.olvidarCarpeta(c[i]) }; cargar()
        }.setNegativeButton("Cancelar", null).show()
    }

    private fun acercaDe() {
        val v = packageManager.getPackageInfo(packageName, 0).versionName
        AlertDialog.Builder(this).setTitle("WiniPDF $v").setMessage(
            "Sin anuncios, sin cuentas y sin permiso de internet: tus documentos no salen del teléfono.\n\n" +
                "Usa Readium Kotlin Toolkit (BSD-3-Clause), libarchive (BSD) con libarchive-android (Apache 2.0) y AndroidX (Apache 2.0)."
        ).setPositiveButton("Cerrar", null).show()
    }

    // ---- cuadrícula ----
    private var filas = emptyList<Any>()   // String: título de sección; List: tira de recientes; Documento: portada

    private fun pintar() {
        val q = buscador.text.toString().trim()
        val t = todos.filter { (filtro == null || it.formato == filtro) && (q.isEmpty() || sinAcentos(it.nombre).contains(sinAcentos(q))) }
        filas = buildList {
            if (q.isEmpty() && filtro == null && recientes.isNotEmpty()) { add("Recientes"); add(recientes); add("Todos") }
            addAll(t); if (t.isEmpty() && todos.isNotEmpty()) add("Nada con ese nombre o formato")
        }
        vacio.visibility = if (todos.isEmpty()) View.VISIBLE else View.GONE
        filtros.removeAllViews()
        if (todos.isNotEmpty()) for (f in listOf<Formato?>(null) + Formato.entries.filter { f -> todos.any { it.formato == f } }) {
            val si = f == filtro
            filtros.addView(texto(if (f == null) "Todos" else if (f == Formato.COMIC) "Cómics" else f.etiqueta, 14f, if (si) R.color.sobre_boton else R.color.texto, si).apply {
                gravity = Gravity.CENTER; setPadding(dp(16), 0, dp(16), 0); background = tocable(getColor(if (si) R.color.boton else R.color.panel), dp(18)); setOnClickListener { filtro = f; pintar() }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(36)).apply { marginEnd = dp(8) })
        }
        @Suppress("NotifyDataSetChanged") cuadricula.notifyDataSetChanged()
    }

    private fun sinAcentos(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    private inner class Celda(val v: LinearLayout, val portada: ImageView, val reserva: TextView, val barra: View, val resto: View, val nombre: TextView, val detalle: TextView) : RecyclerView.ViewHolder(v) {
        fun poner(d: Documento) {
            reserva.text = d.formato.etiqueta; nombre.text = d.nombre
            detalle.text = when { d.progreso >= (if (d.formato == Formato.EPUB) .98f else .999f) -> "Leído"; d.posicion == null -> d.formato.etiqueta; else -> "${(d.progreso * 100).toInt()} %" }
            (barra.layoutParams as LinearLayout.LayoutParams).weight = d.progreso; (resto.layoutParams as LinearLayout.LayoutParams).weight = 1 - d.progreso
            (barra.parent as View).visibility = if (d.posicion == null) View.INVISIBLE else View.VISIBLE; (barra.parent as View).requestLayout()
            Portadas.poner(portada, d) { t -> base.ponerTitulo(d.id, t); v.post { if (portada.tag == d.id) nombre.text = t } }
            v.contentDescription = "${d.nombre}, ${d.formato.etiqueta}, ${detalle.text}"
            v.setOnClickListener { AbrirActivity.abrir(this@MainActivity, d) }
            v.setOnLongClickListener { opciones(d); true }
        }
    }

    private fun celda(ancho: Int, altoPortada: Int): Celda {
        val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(6), dp(6), dp(10)); background = tocable(0, dp(12)); layoutParams = RecyclerView.LayoutParams(ancho, WRAP_CONTENT) }
        val marco = FrameLayout(this).apply { background = redondo(getColor(R.color.panel), dp(8)); clipToOutline = true }
        val reserva = texto("", 16f, R.color.ambar, true).apply { gravity = Gravity.CENTER }
        val img = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        marco.addView(reserva, MATCH_PARENT, MATCH_PARENT); marco.addView(img, MATCH_PARENT, MATCH_PARENT)
        v.addView(marco, MATCH_PARENT, altoPortada)
        val barra = View(this).apply { setBackgroundColor(getColor(R.color.boton)) }; val resto = View(this)
        val riel = LinearLayout(this).apply { background = redondo(getColor(R.color.borde), dp(2)); clipToOutline = true; addView(barra, LinearLayout.LayoutParams(0, MATCH_PARENT, 0f)); addView(resto, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f)) }
        v.addView(riel, LinearLayout.LayoutParams(MATCH_PARENT, dp(3)).apply { topMargin = dp(6); bottomMargin = dp(4) })
        val nombre = texto("", 13f).apply { setLines(2); ellipsize = TextUtils.TruncateAt.END }; val detalle = texto("", 12f, R.color.texto2)
        v.addView(nombre); v.addView(detalle)
        return Celda(v, img, reserva, barra, resto, nombre, detalle)
    }

    private inner class Tira(val datos: List<Documento>) : RecyclerView.Adapter<Celda>() {
        override fun getItemCount() = datos.size
        override fun onCreateViewHolder(p: ViewGroup, t: Int) = celda(dp(124), dp(158))
        override fun onBindViewHolder(c: Celda, i: Int) = c.poner(datos[i])
    }

    private val cuadricula = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = filas.size
        override fun getItemViewType(i: Int) = when (filas[i]) { is String -> 0; is List<*> -> 1; else -> 2 }
        override fun onCreateViewHolder(p: ViewGroup, t: Int): RecyclerView.ViewHolder = when (t) {
            0 -> object : RecyclerView.ViewHolder(texto("", 16f, negrita = true).apply { setPadding(dp(6), dp(12), dp(6), dp(6)); layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT) }) {}
            1 -> object : RecyclerView.ViewHolder(RecyclerView(this@MainActivity).apply { layoutManager = androidx.recyclerview.widget.LinearLayoutManager(context, RecyclerView.HORIZONTAL, false); layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT) }) {}
            else -> celda(MATCH_PARENT, dp(150))
        }
        @Suppress("UNCHECKED_CAST")
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) { when (val f = filas[i]) {
            is String -> (h.itemView as TextView).text = f
            is List<*> -> (h.itemView as RecyclerView).adapter = Tira(f as List<Documento>)
            is Documento -> (h as Celda).poner(f)
        } }
    }

    private fun opciones(d: Documento) {
        val o = ArrayList<Pair<String, () -> Unit>>()
        if (d.abierto > 0) o += "Quitar de recientes" to { base.quitarDeRecientes(d.id) }
        if (d.posicion != null) o += "Olvidar por dónde iba" to { base.reiniciar(d.id) }
        if (base.esSuelto(d.id)) o += "Quitar de la biblioteca (no borra el archivo)" to { base.quitar(d) }
        if (o.isEmpty()) return
        AlertDialog.Builder(this).setTitle(d.nombre).setItems(o.map { it.first }.toTypedArray()) { _, i -> o[i].second(); cargar() }.show()
    }
}
