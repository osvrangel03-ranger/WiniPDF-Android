package app.winipdf

import android.app.Application
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate

class App : Application() {
    override fun onCreate() { super.onCreate(); AppCompatDelegate.setDefaultNightMode(temas[tema(this)].second) }

    companion object {
        private val temas = listOf(
            "Como el teléfono" to AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            "WiniAmber (claro)" to AppCompatDelegate.MODE_NIGHT_NO,
            "WiniCarbon (oscuro)" to AppCompatDelegate.MODE_NIGHT_YES,
        )
        fun ajustes(c: Context) = c.getSharedPreferences("ajustes", MODE_PRIVATE)!!
        private fun tema(c: Context) = ajustes(c).getInt("tema", 0).coerceIn(0, 2)

        fun elegirTema(c: Context) {
            AlertDialog.Builder(c).setTitle("Tema").setSingleChoiceItems(temas.map { it.first }.toTypedArray(), tema(c)) { d, i ->
                ajustes(c).edit().putInt("tema", i).apply(); d.dismiss(); AppCompatDelegate.setDefaultNightMode(temas[i].second)
            }.show()
        }
    }
}

// ---- piezas de interfaz ----

fun Context.dp(v: Number) = (v.toFloat() * resources.displayMetrics.density + .5f).toInt()

fun redondo(color: Int, radio: Int) = GradientDrawable().apply { setColor(color); cornerRadius = radio.toFloat() }

fun Context.tocable(fondo: Int, radio: Int) = RippleDrawable(ColorStateList.valueOf(0x33B0680A), redondo(fondo, radio), redondo(-1, radio))

fun Context.texto(t: String, sp: Float, color: Int = R.color.texto, negrita: Boolean = false) = TextView(this).apply {
    text = t; setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); setTextColor(getColor(color))
    if (negrita) typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
}

fun Context.icono(dibujo: Int, descripcion: String, alTocar: (View) -> Unit) = ImageButton(this).apply {
    setImageResource(dibujo); contentDescription = descripcion; tooltipText = descripcion
    scaleType = ImageView.ScaleType.CENTER; setBackgroundResource(TypedValue().also { theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, it, true) }.resourceId)
    minimumWidth = dp(48); minimumHeight = dp(48); setOnClickListener(alTocar)
}
