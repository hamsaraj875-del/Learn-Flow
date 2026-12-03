package com.example.learnflow.documents

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.PopupMenu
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

class FolderDocumentsActivity : AppCompatActivity() {

    private lateinit var storage: DocumentStorageManager
    private lateinit var adapter: DocumentAdapter

    private lateinit var tvFolderName: TextView
    private lateinit var tvFolderCount: TextView
    private lateinit var etSearch: EditText
    private lateinit var tvSort: TextView
    private lateinit var rvDocuments: RecyclerView
    private lateinit var emptyState: View
    private lateinit var emptyTitle: TextView
    private lateinit var emptySubtitle: TextView
    private lateinit var progressBar: ProgressBar

    private var folderId: Long = -1L
    private var currentFolder: FolderEntity? = null
    private var folderItems = emptyList<DocumentEntity>()
    private var newestFirst = true

    private val pdfPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            uri?.let { importPdf(it) }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_folder_documents)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        folderId = intent.getLongExtra(EXTRA_FOLDER_ID, -1L)
        if (folderId <= 0L) {
            Toast.makeText(this, "Folder not found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        storage = DocumentStorageManager(this)

        tvFolderName = findViewById(R.id.tvFolderName)
        tvFolderCount = findViewById(R.id.tvFolderDocumentCount)
        etSearch = findViewById(R.id.etSearchFolderDocument)
        tvSort = findViewById(R.id.tvSortFolderDocuments)
        rvDocuments = findViewById(R.id.rvFolderDocuments)
        emptyState = findViewById(R.id.layoutFolderEmpty)
        emptyTitle = findViewById(R.id.tvFolderEmptyTitle)
        emptySubtitle = findViewById(R.id.tvFolderEmptySubtitle)
        progressBar = findViewById(R.id.progressFolderDocuments)

        adapter = DocumentAdapter(
            onOpen = { openPdf(it) },
            onMove = { showMoveDialog(it) },
            onDelete = { askDeleteDocument(it) }
        )

        rvDocuments.layoutManager = LinearLayoutManager(this)
        rvDocuments.adapter = adapter

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener {
            finish()
        }

        findViewById<ImageButton>(R.id.btnFolderMenu).setOnClickListener { anchor ->
            showFolderMenu(anchor)
        }

        findViewById<TextView>(R.id.btnAddFolderDocument).setOnClickListener {
            pdfPicker.launch(arrayOf("application/pdf"))
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderDocuments()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        tvSort.setOnClickListener {
            newestFirst = !newestFirst
            updateSortText()
            renderDocuments()
        }

        updateSortText()
        loadFolderAndDocuments()
    }

    override fun onResume() {
        super.onResume()
        if (folderId > 0L) {
            loadFolderAndDocuments()
        }
    }

    private fun loadFolderAndDocuments() {
        lifecycleScope.launch {
            if (folderItems.isEmpty() && currentFolder == null) {
                progressBar.visibility = View.VISIBLE
            }
            try {
                val (folder, docs) = withContext(Dispatchers.IO) {
                    val loadedFolder = storage.getFolderById(folderId)
                    val loadedDocs = if (loadedFolder != null) {
                        storage.getDocumentsInFolder(folderId)
                    } else {
                        emptyList()
                    }
                    loadedFolder to loadedDocs
                }

                if (folder == null) {
                    Toast.makeText(this@FolderDocumentsActivity, "Folder no longer exists", Toast.LENGTH_SHORT).show()
                    finish()
                    return@launch
                }

                currentFolder = folder
                tvFolderName.text = folder.name
                folderItems = docs
                tvFolderCount.text = if (docs.size == 1) "1 file" else "${docs.size} files"
                renderDocuments()
            } catch (e: Exception) {
                showError(e.message ?: "Could not load folder")
            } finally {
                progressBar.visibility = View.GONE
            }
        }
    }

    private fun renderDocuments() {
        val query = etSearch.text.toString().trim().lowercase(Locale.getDefault())

        var filtered = folderItems.filter { item ->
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
            rvDocuments.visibility = View.GONE
            if (query.isNotEmpty()) {
                emptyTitle.text = "No matching PDFs"
                emptySubtitle.text = "Try a different search term."
            } else {
                emptyTitle.text = "This folder is empty"
                emptySubtitle.text = "Tap + Add PDF to add documents directly into this folder."
            }
        } else {
            emptyState.visibility = View.GONE
            rvDocuments.visibility = View.VISIBLE
        }
    }

    private fun updateSortText() {
        tvSort.text = if (newestFirst) "Newest first ↓" else "Oldest first ↑"
    }

    // --------------------------------------------------
    // FOLDER ACTIONS
    // --------------------------------------------------

    private fun showFolderMenu(anchor: View) {
        val folder = currentFolder ?: return
        val popup = PopupMenu(this, anchor)
        popup.menu.add("Rename folder").setOnMenuItemClickListener {
            showRenameFolderDialog(folder)
            true
        }
        popup.menu.add("Delete folder").setOnMenuItemClickListener {
            askDeleteFolder(folder)
            true
        }
        popup.show()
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
                        loadFolderAndDocuments()
                        Toast.makeText(this@FolderDocumentsActivity, "Folder renamed", Toast.LENGTH_SHORT).show()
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
                        Toast.makeText(this@FolderDocumentsActivity, "Folder deleted", Toast.LENGTH_SHORT).show()
                        finish()
                    } catch (e: Exception) {
                        showError(e.message ?: "Could not delete folder")
                    }
                }
            }
            .show()
    }

    // --------------------------------------------------
    // DOCUMENT ACTIONS
    // --------------------------------------------------

    private fun importPdf(uri: Uri) {
        lifecycleScope.launch {
            progressBar.visibility = View.VISIBLE
            try {
                withContext(Dispatchers.IO) {
                    storage.savePdfFromUri(
                        uri = uri,
                        source = DocumentStorageManager.MANUAL,
                        folderId = folderId
                    )
                }
                loadFolderAndDocuments()
                Toast.makeText(this@FolderDocumentsActivity, "PDF saved to folder", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                progressBar.visibility = View.GONE
                showError(e.message ?: "Could not save PDF")
            }
        }
    }

    private fun showMoveDialog(item: DocumentEntity) {
        lifecycleScope.launch {
            try {
                val otherFolders = withContext(Dispatchers.IO) {
                    storage.getExistingFolders().filter { it.id != folderId }
                }

                val options = mutableListOf("All Files (Root)")
                options.addAll(otherFolders.map { it.name })

                AlertDialog.Builder(this@FolderDocumentsActivity)
                    .setTitle("Move ${item.name}")
                    .setItems(options.toTypedArray()) { _, position ->
                        val destinationFolderId =
                            if (position == 0) null else otherFolders[position - 1].id

                        lifecycleScope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    storage.moveDocument(item.id, destinationFolderId)
                                }
                                loadFolderAndDocuments()
                                Toast.makeText(
                                    this@FolderDocumentsActivity,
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

    private fun openPdf(item: DocumentEntity) {
        try {
            val file = File(item.localPath)
            if (!file.exists()) {
                Toast.makeText(this, "PDF file not found", Toast.LENGTH_SHORT).show()
                loadFolderAndDocuments()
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
                        loadFolderAndDocuments()
                        Toast.makeText(this@FolderDocumentsActivity, "Document deleted", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        showError(e.message ?: "Could not delete document")
                    }
                }
            }
            .show()
    }

    private fun showError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_FOLDER_ID = "extra_folder_id"
    }
}
