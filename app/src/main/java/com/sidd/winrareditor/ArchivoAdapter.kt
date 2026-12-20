package sidd.winrareditor

import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

data class ArchivoItem(
    val uri: Uri,
    val nombre: String,
    var seleccionado: Boolean = true
)

class ArchivoAdapter(
    private val lista: MutableList<ArchivoItem>
) : RecyclerView.Adapter<ArchivoAdapter.ArchivoViewHolder>() {

    class ArchivoViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cbArchivo: CheckBox = view.findViewById(R.id.cbArchivo)
        val tvNombreArchivo: TextView = view.findViewById(R.id.tvNombreArchivo)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ArchivoViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_archivo, parent, false)
        return ArchivoViewHolder(view)
    }

    override fun onBindViewHolder(holder: ArchivoViewHolder, position: Int) {
        val item = lista[position]
        holder.tvNombreArchivo.text = item.nombre
        holder.cbArchivo.setOnCheckedChangeListener(null)
        holder.cbArchivo.isChecked = item.seleccionado
        holder.cbArchivo.setOnCheckedChangeListener { _, isChecked ->
            item.seleccionado = isChecked
        }
    }

    override fun getItemCount(): Int = lista.size

    fun actualizarLista(nuevos: List<ArchivoItem>) {
        lista.clear()
        lista.addAll(nuevos)
        notifyDataSetChanged()
    }

    fun obtenerSeleccionados(): List<ArchivoItem> {
        return lista.filter { it.seleccionado }
    }
}
