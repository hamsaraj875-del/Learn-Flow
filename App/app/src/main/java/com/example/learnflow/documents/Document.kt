package com.example.learnflow.documents

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.learnflow.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class Document : AppCompatActivity() {

    private lateinit var storage: DocumentStorageManager
    private lateinit var adapter: DocumentAdapter
    private lateinit var folderAdapter: FolderAdapter

    private lateinit var emptyState: View
    private lateinit var emptyTitle: TextView
    private lateinit var emptySubtitle: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var recycler: RecyclerView
    private lateinit var folderRecycler: RecyclerView
    private lateinit var emptyFoldersView: TextView
    private lateinit var count: TextView
    private lateinit var sectionTitle: TextView
    private lateinit var search: EditText
    private lateinit var sortButton: TextView

    private lateinit var filterAll: TextView
    private lateinit var filterChat: TextView
    private lateinit var filterTests: TextView

    private var allItems = emptyList<DocumentEntity>()

    private enum class DocumentFilter {
        ALL, CHAT, TEST
    }

    private var currentFilter = DocumentFilter.ALL
    private var newestFirst = true

    private val pdfPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            uri?.let { importPdf(it) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_document)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        storage = DocumentStorageManager(this)

        emptyState = findViewById(R.id.layoutEmptyDocuments)
        emptyTitle = findViewById(R.id.tvEmptyDocumentsTitle)
        emptySubtitle = findViewById(R.id.tvEmptyDocumentsSubtitle)
        progressBar = findViewById(R.id.progressDocuments)
        recycler = findViewById(R.id.rvDocuments)
        folderRecycler = findViewById(R.id.rvFolders)
        emptyFoldersView = findViewById(R.id.tvEmptyFolders)
        count = findViewById(R.id.tvDocumentCount)
        sectionTitle = findViewById(R.id.tvDocumentsSectionTitle)
        search = findViewById(R.id.etSearchDocument)
        sortButton = findViewById(R.id.tvSortDocuments)

        filterAll = findViewById(R.id.filterAll)
        filterChat = findViewById(R.id.filterChat)
        filterTests = findViewById(R.id.filterTests)

        adapter = DocumentAdapter(
            onOpen = { openPdf(it) },
            onMove = { showMoveDialog(it) },
            onDelete = { askDeleteDocument(it) }
        )

        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        folderAdapter = FolderAdapter(
            onClick = { openFolder(it) },
            onLongClick = { showFolderOptions(it) }
        )

        folderRecycler.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        folderRecycler.adapter = folderAdapter

        findViewById<TextView>(R.id.btnCreateFolder).setOnClickListener {
            showCreateFolderDialog()
        }

        findViewById<TextView>(R.id.btnAddDocument).setOnClickListener {
            pdfPicker.launch(arrayOf("application/pdf"))
        }

        filterAll.setOnClickListener { setFilter(DocumentFilter.ALL) }
        filterChat.setOnClickListener { setFilter(DocumentFilter.CHAT) }
        filterTests.setOnClickListener { setFilter(DocumentFilter.TEST) }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderDocuments()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        sortButton.setOnClickListener {
            newestFirst = !newestFirst
            updateSortText()
            renderDocuments()
        }

        updateFilterStyle()
        updateSortText()
        refreshAll()
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
    }

    private fun refreshAll() {
        refreshFolders()
        refreshDocuments()
    }

    // --------------------------------------------------
    // FOLDERS
    // --------------------------------------------------

    private fun showCreateFolderDialog() {
        val input = EditText(this).apply {
            hint = "Enter folder name"
            setSingleLine(true)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        AlertDialog.Builder(this)
            .setTitle("Create folder")
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Create") { _, _ ->
                val folderName = input.text.toString().trim()
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            storage.createFolder(folderName)
                        }
                        refreshFolders()
                        Toast.makeText(this@Document, "Folder created", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        showError(e.message ?: "Could not create folder")
                    }
                }
            }
            .show()
    }

    private fun refreshFolders() {
        lifecycleScope.launch {
            try {
                val folderItems = withContext(Dispatchers.IO) {
                    val folders = storage.getExistingFolders()
                    val counts = storage.getFolderDocumentCounts()
                    folders.map { folder ->
                        FolderItem(folder = folder, documentCount = counts[folder.id] ?: 0)
                    }
                }

                folderAdapter.submitList(folderItems)
                if (folderItems.isEmpty()) {
                    folderRecycler.visibility = View.GONE
                    emptyFoldersView.visibility = View.VISIBLE
                } else {
                    folderRecycler.visibility = View.VISIBLE
                    emptyFoldersView.visibility = View.GONE
                }
            } catch (e: Exception) {
                showError(e.message ?: "Could not load folders")
            }
        }
    }

    private fun openFolder(folder: FolderEntity) {
        val intent = Intent(this, FolderDocumentsActivity::class.java).apply {
            putExtra(FolderDocumentsActivity.EXTRA_FOLDER_ID, folder.id)
        }
        startActivity(intent)
    }

    private fun showFolderOptions(folder: FolderEntity) {
        val options = arrayOf("Open", "Rename", "Delete")
        AlertDialog.Builder(this)
            .setTitle(folder.name)
            .setItems(options) { _, position ->
                when (position) {
                    0 -> openFolder(folder)
                    1 -> showRenameFolderDialog(folder)
                    2 -> askDeleteFolder(folder)
                }
            }
            .show()
    }

    private fun showRenameFolderDialog(folder: FolderEntity) {
        val input = EditText(this).apply {
            setText(folder.name)
            setSelection(folder.name.length)
            setSingleLine(true)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }

        AlertDialog.Builder(this)
            .setTitle("Rename folder")
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                val newName = input.text.toString().trim()
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            storage.renameFolder(folder.id, newName)
                        }
                        refreshFolders()
                        Toast.makeText(this@Document, "Folder renamed", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        showError(e.message ?: "Could not rename folder")
                    }
                }
            }
            .show()
    }

    private fun askDeleteFolder(folder: FolderEntity) {
        AlertDialog.Builder(this)
            .setTitle("Delete folder?")
            .setMessage("The folder will be deleted, and its PDFs will remain in All Files.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            storage.deleteFolder(folder.id)
                        }
                        refreshAll()
                        Toast.makeText(this@Document, "Folder deleted", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        showError(e.message ?: "Could not delete folder")
                    }
                }
            }
            .show()
    }

    // --------------------------------------------------
    // MOVE DOCUMENT
    // --------------------------------------------------

    private fun showMoveDialog(item: DocumentEntity) {
        lifecycleScope.launch {
            try {
                val folders = withContext(Dispatchers.IO) {
                    storage.getExistingFolders()
                }

                val options = mutableListOf("All Files (Root)")
                options.addAll(folders.map { it.name })

                AlertDialog.Builder(this@Document)
                    .setTitle("Move ${item.name}")
                    .setItems(options.toTypedArray()) { _, position ->
                        val destinationFolderId =
                            if (position == 0) null else folders[position - 1].id

                        lifecycleScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    storage.moveDocument(item.id, destinationFolderId)
                                }
                                refreshAll()
                                Toast.makeText(
                                    this@Document,
                                    if (destinationFolderId == null) "Moved to All Files" else "Moved to folder",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } catch (e: Exception) {
                                showError(e.message ?: "Could not move document")
                            }
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            } catch (e: Exception) {
                showError(e.message ?: "Could not load folders")
            }
        }
    }

    // --------------------------------------------------
    // IMPORT PDF
    // --------------------------------------------------

    private fun importPdf(uri: Uri) {
        lifecycleScope.launch {
            progressBar.visibility = View.VISIBLE
            try {
                withContext(Dispatchers.IO) {
                    storage.savePdfFromUri(
                        uri = uri,
                        source = DocumentStorageManager.MANUAL,
                        folderId = null
                    )
                }

                if (currentFilter != DocumentFilter.ALL) {
                    currentFilter = DocumentFilter.ALL
                    updateFilterStyle()
                }

                refreshDocuments()
                Toast.makeText(this@Document, "PDF saved successfully", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                progressBar.visibility = View.GONE
                showError(e.message ?: "Could not save PDF")
            }
        }
    }

    // --------------------------------------------------
    // DOCUMENTS
    // --------------------------------------------------

    private fun refreshDocuments() {
        lifecycleScope.launch {
            if (allItems.isEmpty()) {
                progressBar.visibility = View.VISIBLE
            }
            try {
                val documents = withContext(Dispatchers.IO) {
                    when (currentFilter) {
                        DocumentFilter.ALL -> storage.getRootDocuments()
                        DocumentFilter.CHAT -> storage.getDocumentsBySource(DocumentStorageManager.CHAT)
                        DocumentFilter.TEST -> storage.getDocumentsBySource(DocumentStorageManager.TEST)
                    }
                }

                allItems = documents
                count.text = formatFileCount(documents.size)
                renderDocuments()
            } catch (e: Exception) {
                showError(e.message ?: "Could not load documents")
            } finally {
                progressBar.visibility = View.GONE
            }
        }
    }

    private fun setFilter(filter: DocumentFilter) {
        if (currentFilter == filter) return
        currentFilter = filter
        updateFilterStyle()
        refreshDocuments()
    }

    private fun updateFilterStyle() {
        val selectedText = Color.parseColor("#0B1020")
        val normalText = Color.parseColor("#A0A6B5")

        val filters = listOf(
            filterAll to (currentFilter == DocumentFilter.ALL),
            filterChat to (currentFilter == DocumentFilter.CHAT),
            filterTests to (currentFilter == DocumentFilter.TEST)
        )

        filters.forEach { (view, isSelected) ->
            view.setBackgroundResource(
                if (isSelected) R.drawable.bg_filter_selected else R.drawable.bg_filter_unselected
            )
            view.setTextColor(if (isSelected) selectedText else normalText)
            view.setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
        }

        sectionTitle.text = when (currentFilter) {
            DocumentFilter.ALL -> "All Files"
            DocumentFilter.CHAT -> "Chat PDFs"
            DocumentFilter.TEST -> "Test PDFs"
        }
    }

    private fun renderDocuments() {
        val query = search.text.toString().trim().lowercase(Locale.getDefault())

        var filtered = allItems.filter { item ->
            item.name.lowercase(Locale.getDefault()).contains(query)
        }

        filtered = if (newestFirst) {
            filtered.sortedByDescending { it.addedAt }
        } else {
            filtered.sortedBy { it.addedAt }
        }

        adapter.submitList(filtered)

        if (filtered.isEmpty()) {
            emptyState.visibility = View.VISIBLE
            recycler.visibility = View.GONE
            if (query.isNotEmpty()) {
                emptyTitle.text = "No matching PDFs"
                emptySubtitle.text = "Try a different search term."
            } else {
                emptyTitle.text = when (currentFilter) {
                    DocumentFilter.ALL -> "No root documents yet"
                    DocumentFilter.CHAT -> "No Chat PDFs yet"
                    DocumentFilter.TEST -> "No Test PDFs yet"
                }
                emptySubtitle.text = when (currentFilter) {
                    DocumentFilter.ALL -> "Tap + Add PDF below or save documents from Chat and Tests."
                    DocumentFilter.CHAT -> "PDFs uploaded or saved in Chat will appear here."
                    DocumentFilter.TEST -> "PDFs used in Tests will appear here."
                }
            }
        } else {
            emptyState.visibility = View.GONE
            recycler.visibility = View.VISIBLE
        }
    }

    private fun updateSortText() {
        sortButton.text = if (newestFirst) "Newest first ↓" else "Oldest first ↑"
    }

    // --------------------------------------------------
    // OPEN AND DELETE PDF
    // --------------------------------------------------

    private fun openPdf(item: DocumentEntity) {
        try {
            val file = File(item.localPath)
            if (!file.exists()) {
                Toast.makeText(this, "PDF file not found", Toast.LENGTH_SHORT).show()
                refreshAll()
                return
            }

            val uri = FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                file
            )

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            showError("No PDF viewer app is installed")
        } catch (e: Exception) {
            showError(e.message ?: "Could not open PDF")
        }
    }

    private fun askDeleteDocument(item: DocumentEntity) {
        AlertDialog.Builder(this)
            .setTitle("Delete document?")
            .setMessage("Are you sure you want to permanently delete ${item.name}?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                lifecycleScope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            storage.deleteDocument(item)
                        }
                        refreshAll()
                        Toast.makeText(this@Document, "Document deleted", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        showError(e.message ?: "Could not delete document")
                    }
                }
            }
            .show()
    }

    // --------------------------------------------------
    // HELPERS
    // --------------------------------------------------

    private fun formatFileCount(countValue: Int): String =
        if (countValue == 1) "1 file" else "$countValue files"

    private fun showError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}

// --------------------------------------------------
// FOLDER ADAPTER
// --------------------------------------------------

private data class FolderItem(
    val folder: FolderEntity,
    val documentCount: Int
)

private class FolderAdapter(
    private val onClick: (FolderEntity) -> Unit,
    private val onLongClick: (FolderEntity) -> Unit
) : RecyclerView.Adapter<FolderAdapter.FolderHolder>() {

    private var folders: List<FolderItem> = emptyList()

    fun submitList(newFolders: List<FolderItem>) {
        folders = newFolders
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FolderHolder {
        val context = parent.context
        val density = context.resources.displayMetrics.density

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginEnd = (12 * density).toInt()
            }
            minimumWidth = (140 * density).toInt()
            setPadding(
                (16 * density).toInt(),
                (12 * density).toInt(),
                (16 * density).toInt(),
                (12 * density).toInt()
            )
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#151E30"))
                cornerRadius = 16 * density
                setStroke((1 * density).toInt(), Color.parseColor("#263046"))
            }
        }

        val nameView = TextView(context).apply {
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        val countView = TextView(context).apply {
            textSize = 11f
            setTextColor(Color.parseColor("#FF9D32"))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (4 * density).toInt()
            }
        }

        container.addView(nameView)
        container.addView(countView)

        return FolderHolder(container, nameView, countView)
    }

    override fun onBindViewHolder(holder: FolderHolder, position: Int) {
        holder.bind(folders[position])
    }

    override fun getItemCount(): Int = folders.size

    inner class FolderHolder(
        private val container: LinearLayout,
        private val nameView: TextView,
        private val countView: TextView
    ) : RecyclerView.ViewHolder(container) {

        fun bind(item: FolderItem) {
            val folder = item.folder
            nameView.text = "📁  ${folder.name}"
            countView.text = if (item.documentCount == 1) "1 PDF" else "${item.documentCount} PDFs"

            container.setOnClickListener { onClick(folder) }
            container.setOnLongClickListener {
                onLongClick(folder)
                true
            }
        }
    }
}
