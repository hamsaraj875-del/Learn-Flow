
package com.example.learnflow.documents

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.learnflow.R
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class DocumentAdapter(
    private val onOpen: (DocumentEntity) -> Unit,
    private val onDelete: (DocumentEntity) -> Unit
) : RecyclerView.Adapter<DocumentAdapter.Holder>() {

    private val items = mutableListOf<DocumentEntity>()

    fun submitList(list: List<DocumentEntity>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_document, parent, false)

        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {

        private val name: TextView =
            view.findViewById<TextView>(R.id.tvDocumentName)

        private val details: TextView =
            view.findViewById<TextView>(R.id.tvDocumentDetails)

        private val size: TextView =
            view.findViewById<TextView>(R.id.tvDocumentSize)

        private val menu: ImageView =
            view.findViewById<ImageView>(R.id.ivDocumentMenu)

        fun bind(item: DocumentEntity) {

            name.text = item.name

            val source = when (item.source) {
                DocumentStorageManager.CHAT -> "Chat"
                DocumentStorageManager.TEST -> "Test"
                else -> "Added manually"
            }

            val date = DateFormat
                .getDateInstance(DateFormat.MEDIUM)
                .format(Date(item.addedAt))

            details.text = "$source • $date"
            size.text = formatSize(item.sizeBytes)

            itemView.setOnClickListener {
                onOpen(item)
            }

            menu.setOnClickListener { anchor ->

                val popupMenu = PopupMenu(anchor.context, anchor)

                popupMenu.menu.add("Open").setOnMenuItemClickListener {
                    onOpen(item)
                    true
                }

                popupMenu.menu.add("Delete").setOnMenuItemClickListener {
                    onDelete(item)
                    true
                }

                popupMenu.show()
            }
        }

        private fun formatSize(bytes: Long): String {
            return when {
                bytes < 1024 -> "$bytes B"
                bytes < 1024 * 1024 ->
                    String.format(Locale.getDefault(), "%.1f KB", bytes / 1024.0)
                else ->
                    String.format(
                        Locale.getDefault(),
                        "%.1f MB",
                        bytes / (1024.0 * 1024.0)
                    )
            }
        }
    }
}
