package com.example.learnflow.documents

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.PopupMenu
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.learnflow.R
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class DocumentAdapter(
    private val onOpen: (DocumentEntity) -> Unit,
    private val onMove: (DocumentEntity) -> Unit,
    private val onDelete: (DocumentEntity) -> Unit
) : ListAdapter<DocumentEntity, DocumentAdapter.Holder>(Diff) {

    private object Diff : DiffUtil.ItemCallback<DocumentEntity>() {
        override fun areItemsTheSame(a: DocumentEntity, b: DocumentEntity) = a.id == b.id
        override fun areContentsTheSame(a: DocumentEntity, b: DocumentEntity) = a == b
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_document, parent, false)

        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class Holder(view: View) : RecyclerView.ViewHolder(view) {

        private val name: TextView = view.findViewById(R.id.tvDocumentName)
        private val details: TextView = view.findViewById(R.id.tvDocumentDetails)
        private val size: TextView = view.findViewById(R.id.tvDocumentSize)
        private val menu: ImageView = view.findViewById(R.id.ivDocumentMenu)

        fun bind(item: DocumentEntity) {

            name.text = item.name

            val source = when (item.source) {
                DocumentStorageManager.CHAT -> "Chat"
                DocumentStorageManager.TEST -> "Test"
                DocumentStorageManager.MANUAL -> "Added manually"
                else -> "Other"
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

                popupMenu.menu.add("Move to folder").setOnMenuItemClickListener {
                    onMove(item)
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