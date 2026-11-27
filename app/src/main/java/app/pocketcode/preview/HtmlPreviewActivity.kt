package app.pocketcode.preview

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.pocketcode.editor.EditorDocument
import java.io.File

/** Shows an HTML file in a WebView. Relative links to CSS, JS and images resolve for real files. */
class HtmlPreviewActivity : ComponentActivity() {

    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH)
        val html = intent.getStringExtra(EXTRA_HTML)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "미리보기"

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#181818"))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(4), dp(4), dp(4))
        }
        bar.addView(TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#CCCCCC"))
            textSize = 15f
            maxLines = 1
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(Button(this).apply {
            text = "새로 고침"
            setOnClickListener { web.reload() }
        })
        bar.addView(Button(this).apply {
            text = "닫기"
            setOnClickListener { finish() }
        })
        web = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            @Suppress("DEPRECATION")
            settings.allowFileAccessFromFileURLs = true
            @Suppress("DEPRECATION")
            settings.allowUniversalAccessFromFileURLs = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                    android.util.Log.i("HtmlPreview", "${message.sourceId()}:${message.lineNumber()} ${message.message()}")
                    return true
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val url = request.url
                    if (url.scheme == "http" || url.scheme == "https") {
                        startActivity(Intent(Intent.ACTION_VIEW, url))
                        return true
                    }
                    return false
                }
            }
        }
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        when {
            html != null -> web.loadDataWithBaseURL(path?.let { Uri.fromFile(File(it)).toString() }, html, "text/html", "UTF-8", null)
            path != null -> web.loadUrl(Uri.fromFile(File(path)).toString())
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_PATH = "path"
        private const val EXTRA_HTML = "html"
        private const val EXTRA_TITLE = "title"

        fun intent(context: Context, doc: EditorDocument): Intent {
            val intent = Intent(context, HtmlPreviewActivity::class.java).putExtra(EXTRA_TITLE, doc.name)
            val local = doc.entry?.localFile
            local?.let { intent.putExtra(EXTRA_PATH, it.absolutePath) }
            // Unsaved (or non-file) documents are shown from memory; relative links still resolve for real files.
            if (local == null || doc.dirty) intent.putExtra(EXTRA_HTML, doc.text())
            return intent
        }
    }
}
