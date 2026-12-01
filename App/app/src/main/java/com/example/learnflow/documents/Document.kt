package com.example.learnflow.documents

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.learnflow.R
import com.example.learnflow.documents.DocumentAdapter
import com.example.learnflow.documents.DocumentEntity
import com.example.learnflow.documents.DocumentStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class Document : AppCompatActivity() {
    private lateinit var storage: DocumentStorageManager
    private lateinit var adapter: DocumentAdapter
    private lateinit var emptyState: LinearLayout
    private lateinit var recycler: RecyclerView
    private lateinit var count: TextView
    private lateinit var search: EditText

    private var allItems: List<DocumentEntity> = emptyList()
    private var filter = ALL
    private var newestFirst = true

    private val pdfPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) importPdf(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_document)

        storage = DocumentStorageManager(this)
        recycler = findViewById(R.id.rvDocuments)
        emptyState = findViewById(R.id.layoutEmptyDocuments)
        count = findViewById(R.id.tvDocumentCount)
        search = findViewById(R.id.etSearchDocument)

        adapter = DocumentAdapter(::openPdf, ::askDelete)
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        findViewById<TextView>(R.id.btnAddDocument).setOnClickListener {
            pdfPicker.launch(arrayOf("application/pdf"))
        }
        findViewById<TextView>(R.id.filterAll).setOnClickListener { chooseFilter(ALL) }
        findViewById<TextView>(R.id.filterChat).setOnClickListener {
            chooseFilter(DocumentStorageManager.CHAT)
        }
        findViewById<TextView>(R.id.filterTests).setOnClickListener {
            chooseFilter(DocumentStorageManager.TEST)
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = render()
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
        findViewById<TextView>(R.id.tvSortDocuments).setOnClickListener {
            newestFirst = !newestFirst
            (it as TextView).text = if (newestFirst) "Recent  ↓" else "Oldest  ↑"
            render()
        }

        updateFilterStyles()
        refreshDocuments()
    }

    override fun onResume() {
        super.onResume()
        if (::storage.isInitialized) refreshDocuments()
    }

    private fun importPdf(uri: Uri) {
        lifecycleScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    storage.savePdfFromUri(uri, DocumentStorageManager.MANUAL)
                }
                Toast.makeText(this@Document, "${saved.name} added", Toast.LENGTH_SHORT).show()
                refreshDocuments()
            } catch (e: Exception) {
                Toast.makeText(this@Document, "Could not save this PDF", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun refreshDocuments() {
        lifecycleScope.launch {
            allItems = withContext(Dispatchers.IO) { storage.getExistingDocuments() }
            count.text = allItems.size.toString()
            render()
        }
    }

    private fun chooseFilter(value: String) {
        filter = value
        updateFilterStyles()
        render()
    }

    private fun updateFilterStyles() {
        listOf(
            R.id.filterAll to ALL,
            R.id.filterChat to DocumentStorageManager.CHAT,
            R.id.filterTests to DocumentStorageManager.TEST
        ).forEach { (id, value) ->
            val view = findViewById<TextView>(id)
            val selected = filter == value
            view.setBackgroundResource(
                if (selected) R.drawable.bg_filter_selected else R.drawable.bg_filter_unselected
            )
            view.setTextColor(Color.parseColor(if (selected) "#111111" else "#B6BAC7"))
            view.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun render() {
        if (!::adapter.isInitialized) return
        val query = search.text.toString().trim().lowercase(Locale.getDefault())
        val filtered = allItems
            .filter { filter == ALL || it.source == filter }
            .filter { it.name.lowercase(Locale.getDefault()).contains(query) }
            .let { if (newestFirst) it.sortedByDescending(DocumentEntity::addedAt)
                   else it.sortedBy(DocumentEntity::addedAt) }

        adapter.submitList(filtered)
        emptyState.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        recycler.visibility = if (filtered.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun openPdf(item: DocumentEntity) {
        val file = File(item.localPath)
        if (!file.isFile) {
            Toast.makeText(this, "This PDF is no longer available", Toast.LENGTH_SHORT).show()
            refreshDocuments()
            return
        }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Install a PDF viewer to open this file", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Unable to open this PDF", Toast.LENGTH_SHORT).show()
        }
    }

    private fun askDelete(item: DocumentEntity) {
        AlertDialog.Builder(this)
            .setTitle("Delete document?")
            .setMessage("Remove ${item.name} from this device?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) { storage.deleteDocument(item) }
                    refreshDocuments()
                }
            }
            .show()
    }

    companion object { private const val ALL = "ALL" }
}
