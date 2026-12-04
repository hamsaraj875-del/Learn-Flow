package com.example.learnflow.update

import android.app.Activity
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.lang.ref.WeakReference
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object AppUpdater {

    private const val UPDATE_API = "https://learn-flow-4nqd.onrender.com/app/update"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 15_000

    private const val COLOR_SURFACE = 0xFF121214.toInt()
    private const val COLOR_SURFACE_ELEVATED = 0xFF1C1C20.toInt()
    private const val COLOR_BORDER = 0xFF2C2C32.toInt()
    private const val COLOR_ORANGE = 0xFFFF9D32.toInt()
    private const val COLOR_ORANGE_TINT = 0x26FF9D32
    private const val COLOR_TEXT_PRIMARY = 0xFFFFFFFF.toInt()
    private const val COLOR_TEXT_SECONDARY = 0xFFA0A6B5.toInt()

    private var activeDialogRef: WeakReference<Dialog>? = null
    private var isCheckingUpdate = false

    private data class Release(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val apkSize: Long,
        val releaseNotes: String,
        val isMandatory: Boolean
    )

    /**
     * Checks the LearnFlow backend for a newer APK release and displays an update dialog
     * if a valid update is available.
     */
    fun check(activity: AppCompatActivity) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (isCheckingUpdate || activeDialogRef?.get()?.isShowing == true) return

        isCheckingUpdate = true
        activity.lifecycleScope.launch {
            try {
                val release = withContext(Dispatchers.IO) {
                    fetchLatestRelease(activity)
                }

                if (release != null && !activity.isFinishing && !activity.isDestroyed) {
                    showUpdateDialog(activity, release)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Fail silently if the update server is unavailable or returns an error.
            } finally {
                isCheckingUpdate = false
            }
        }
    }

    private fun fetchLatestRelease(activity: Activity): Release? {
        val packageInfo = getInstalledPackageInfo(activity) ?: return null
        val installedVersionCode = PackageInfoCompat.getLongVersionCode(packageInfo).toInt()
        val installedVersionName = packageInfo.versionName ?: ""

        val connection = (URL(UPDATE_API).openConnection() as? HttpURLConnection) ?: return null

        return try {
            connection.requestMethod = "POST"
            connection.connectTimeout = CONNECT_TIMEOUT_MS
            connection.readTimeout = READ_TIMEOUT_MS
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("Accept", "application/json")

            val requestBody = JSONObject().apply {
                put("versionCode", installedVersionCode)
                put("versionName", installedVersionName)
            }

            connection.outputStream.use { output ->
                output.write(requestBody.toString().toByteArray(Charsets.UTF_8))
            }

            if (connection.responseCode !in 200..299) {
                return null
            }

            val responseText = connection.inputStream.bufferedReader(Charsets.UTF_8).use {
                it.readText()
            }
            if (responseText.isBlank()) return null

            parseReleaseResponse(responseText, installedVersionCode)
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun getInstalledPackageInfo(activity: Activity): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                activity.packageManager.getPackageInfo(
                    activity.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                activity.packageManager.getPackageInfo(activity.packageName, 0)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseReleaseResponse(responseText: String, installedVersionCode: Int): Release? {
        return try {
            val json = JSONObject(responseText)
            if (!json.optBoolean("success", false) || !json.optBoolean("updateAvailable", false)) {
                return null
            }

            val newVersionCode = json.optInt("versionCode", -1)
            if (newVersionCode <= installedVersionCode) {
                return null
            }

            val apkUrl = json.optString("apkUrl", "").trim()
            if (!isValidHttpUrl(apkUrl)) {
                return null
            }

            val versionName = json.optString("versionName", "").trim()
                .ifEmpty { newVersionCode.toString() }
            val apkSize = json.optLong("apkSize", 0L).coerceAtLeast(0L)
            val releaseNotes = json.optString("releaseNotes", "").trim()
                .ifEmpty { "Performance improvements and bug fixes." }
            val isMandatory = json.optBoolean("isMandatory", false)

            Release(
                versionCode = newVersionCode,
                versionName = versionName,
                apkUrl = apkUrl,
                apkSize = apkSize,
                releaseNotes = releaseNotes,
                isMandatory = isMandatory
            )
        } catch (_: JSONException) {
            null
        }
    }

    private fun isValidHttpUrl(url: String): Boolean {
        if (url.isBlank()) return false
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase(Locale.US)
        return (scheme == "https" || scheme == "http") && !uri.host.isNullOrBlank()
    }

    private fun showUpdateDialog(activity: AppCompatActivity, release: Release) {
        if (activeDialogRef?.get()?.isShowing == true) return

        val dialog = Dialog(activity).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setCancelable(!release.isMandatory)
            setCanceledOnTouchOutside(!release.isMandatory)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        }

        val root = createCardContainer(activity)
        root.addView(
            createBadge(
                activity,
                if (release.isMandatory) "REQUIRED UPDATE" else "UPDATE AVAILABLE"
            )
        )
        root.addView(createTitle(activity, "LearnFlow Update Available"))

        val versionLine = buildString {
            append("Version ")
            append(release.versionName)
            if (release.apkSize > 0L) {
                append(" • ")
                append(formatFileSize(release.apkSize))
            }
        }
        root.addView(createSubtitle(activity, versionLine))

        val explanation = if (release.isMandatory) {
            "A required update for LearnFlow is available. This update is required to continue using the latest supported version.\n\n" +
                "Download the latest APK using the button below. Once downloaded, open the APK and follow Android's installation instructions to update LearnFlow."
        } else {
            "A new version of LearnFlow is available.\n\n" +
                "Download the latest APK using the button below. Once downloaded, open the APK and follow Android's installation instructions to update LearnFlow."
        }
        root.addView(createBody(activity, explanation))
        root.addView(createReleaseNotesCard(activity, release.releaseNotes))

        val buttonRow = createButtonRow(activity)
        if (!release.isMandatory) {
            val laterButton = createSecondaryButton(activity, "Later") {
                dialog.dismiss()
            }
            buttonRow.addView(laterButton, createRowButtonParams(activity, addEndMargin = true))
        }

        val downloadButton = createPrimaryButton(activity, "Download Update") {
            openApkInBrowser(activity, release.apkUrl)
            if (!release.isMandatory) {
                dialog.dismiss()
            }
        }
        buttonRow.addView(downloadButton, createRowButtonParams(activity, addEndMargin = false))

        root.addView(buttonRow)
        dialog.setContentView(root)

        val lifecycleObserver = object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                if (dialog.isShowing) {
                    dialog.dismiss()
                }
                owner.lifecycle.removeObserver(this)
            }
        }
        activity.lifecycle.addObserver(lifecycleObserver)

        activeDialogRef = WeakReference(dialog)
        dialog.setOnDismissListener {
            activity.lifecycle.removeObserver(lifecycleObserver)
            if (activeDialogRef?.get() === dialog) {
                activeDialogRef = null
            }
        }

        dialog.show()
        dialog.window?.setLayout(
            (activity.resources.displayMetrics.widthPixels * 0.90f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun openApkInBrowser(activity: AppCompatActivity, apkUrl: String) {
        if (!isValidHttpUrl(apkUrl)) {
            Toast.makeText(activity, "Invalid update link.", Toast.LENGTH_SHORT).show()
            return
        }

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            activity.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                activity,
                "No browser available to open the download link.",
                Toast.LENGTH_SHORT
            ).show()
        } catch (_: Exception) {
            Toast.makeText(
                activity,
                "Unable to open the download link.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun createCardContainer(activity: Activity): LinearLayout {
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 20), dp(activity, 20), dp(activity, 20), dp(activity, 20))
            background = GradientDrawable().apply {
                setColor(COLOR_SURFACE)
                cornerRadius = dp(activity, 20).toFloat()
                setStroke(dp(activity, 1), COLOR_BORDER)
            }
        }
    }

    private fun createBadge(activity: Activity, label: String): TextView {
        return TextView(activity).apply {
            text = label
            textSize = 11f
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.08f
            setTextColor(COLOR_ORANGE)
            setPadding(dp(activity, 10), dp(activity, 4), dp(activity, 10), dp(activity, 4))
            background = GradientDrawable().apply {
                setColor(COLOR_ORANGE_TINT)
                cornerRadius = dp(activity, 999).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(activity, 12)
            }
        }
    }

    private fun createTitle(activity: Activity, title: String): TextView {
        return TextView(activity).apply {
            text = title
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(COLOR_TEXT_PRIMARY)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(activity, 4)
            }
        }
    }

    private fun createSubtitle(activity: Activity, subtitle: String): TextView {
        return TextView(activity).apply {
            text = subtitle
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(COLOR_ORANGE)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(activity, 12)
            }
        }
    }

    private fun createBody(activity: Activity, message: String): TextView {
        return TextView(activity).apply {
            text = message
            textSize = 14f
            setLineSpacing(0f, 1.3f)
            setTextColor(COLOR_TEXT_SECONDARY)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun createReleaseNotesCard(activity: Activity, releaseNotes: String): LinearLayout {
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 14), dp(activity, 12), dp(activity, 14), dp(activity, 12))
            background = GradientDrawable().apply {
                setColor(COLOR_SURFACE_ELEVATED)
                cornerRadius = dp(activity, 12).toFloat()
                setStroke(dp(activity, 1), COLOR_BORDER)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(activity, 14)
            }

            addView(
                TextView(activity).apply {
                    text = "What's New"
                    textSize = 12f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(COLOR_TEXT_PRIMARY)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = dp(activity, 4)
                    }
                }
            )
            addView(
                TextView(activity).apply {
                    text = releaseNotes
                    textSize = 13f
                    setLineSpacing(0f, 1.25f)
                    setTextColor(COLOR_TEXT_SECONDARY)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
            )
        }
    }

    private fun createButtonRow(activity: Activity): LinearLayout {
        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(activity, 20)
            }
        }
    }

    private fun createRowButtonParams(
        activity: Activity,
        addEndMargin: Boolean
    ): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            0,
            dp(activity, 46),
            1f
        ).apply {
            if (addEndMargin) {
                marginEnd = dp(activity, 10)
            }
        }
    }

    private fun createPrimaryButton(
        activity: Activity,
        label: String,
        onClick: () -> Unit
    ): Button {
        return Button(activity).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFF000000.toInt())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            stateListAnimator = null
            background = GradientDrawable().apply {
                setColor(COLOR_ORANGE)
                cornerRadius = dp(activity, 12).toFloat()
            }
            setOnClickListener { onClick() }
        }
    }

    private fun createSecondaryButton(
        activity: Activity,
        label: String,
        onClick: () -> Unit
    ): Button {
        return Button(activity).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(COLOR_TEXT_PRIMARY)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            stateListAnimator = null
            background = GradientDrawable().apply {
                setColor(COLOR_SURFACE_ELEVATED)
                cornerRadius = dp(activity, 12).toFloat()
                setStroke(dp(activity, 1), COLOR_BORDER)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun formatFileSize(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }

    private fun dp(activity: Activity, value: Int): Int {
        return (value * activity.resources.displayMetrics.density).toInt()
    }
}
