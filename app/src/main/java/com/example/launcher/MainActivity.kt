package com.example.launcher

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.*
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.text.TextUtils
import android.view.*
import android.widget.*

class MainActivity : Activity() {
    private class App(val name: String, val pkg: String, val cls: String, val icon: Drawable)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private lateinit var pager: Pager
    private lateinit var pages: LinearLayout
    private lateinit var dock: LinearLayout
    private lateinit var dots: TextView
    private var rest = listOf<App>()

    private inner class Pager(c: Context) : HorizontalScrollView(c) {
        var page = 0
        private var startX = 0
        override fun fling(velocityX: Int) {}
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            if (e.action == MotionEvent.ACTION_DOWN) startX = scrollX
            val handled = super.dispatchTouchEvent(e)
            if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) {
                val d = scrollX - startX
                if (d > width / 6) go(page + 1) else if (d < -width / 6) go(page - 1) else go(page)
            }
            return handled
        }
        fun go(p: Int) {
            page = p.coerceIn(0, maxOf(0, pages.childCount - 1))
            post { smoothScrollTo(page * width, 0) }
            dots.text = (0 until pages.childCount).joinToString("  ") { if (it == page) "●" else "○" }
        }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            post { fill() }
        }
    }

    private fun gloss(src: Drawable): Drawable {
        val s = dp(58)
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = s * 0.18f
        c.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, s.toFloat(), s.toFloat()), r, r, Path.Direction.CW) })
        c.drawColor(Color.WHITE)
        val old = src.copyBounds()
        val out = s / 10
        src.setBounds(-out, -out, s + out, s + out)
        src.draw(c)
        src.bounds = old
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, s * 0.5f, 0x99FFFFFF.toInt(), 0x22FFFFFF, Shader.TileMode.CLAMP)
        c.drawOval(RectF(-s * 0.3f, -s * 0.55f, s * 1.3f, s * 0.5f), p)
        return BitmapDrawable(resources, bmp)
    }

    private fun cell(app: App) = TextView(this).apply {
        text = app.name
        textSize = 11f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER_HORIZONTAL
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(Color.WHITE)
        setShadowLayer(3f, 0f, 2f, Color.BLACK)
        setPadding(dp(3), dp(10), dp(3), 0)
        compoundDrawablePadding = dp(5)
        app.icon.setBounds(0, 0, dp(58), dp(58))
        setCompoundDrawables(null, app.icon, null, null)
        setOnClickListener {
            runCatching {
                startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName(app.pkg, app.cls)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { Toast.makeText(context, "Не удалось открыть", Toast.LENGTH_SHORT).show() }
        }
        setOnLongClickListener {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + app.pkg)))
            true
        }
    }

    private fun row(apps: List<App>) = LinearLayout(this).apply {
        weightSum = 4f
        apps.forEach { addView(cell(it), LinearLayout.LayoutParams(0, -2, 1f)) }
    }

    private fun fill() {
        if (pager.width == 0) return
        pages.removeAllViews()
        val rows = maxOf(1, pager.height / dp(98))
        rest.chunked(rows * 4).forEach { page ->
            val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            page.chunked(4).forEach { column.addView(row(it), LinearLayout.LayoutParams(-1, dp(98))) }
            pages.addView(column, LinearLayout.LayoutParams(pager.width, -1))
        }
        pager.go(pager.page)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.statusBarColor = Color.BLACK
        pages = LinearLayout(this)
        pager = Pager(this).apply { isHorizontalScrollBarEnabled = false; addView(pages) }
        dots = TextView(this).apply { gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 10f }
        dock = LinearLayout(this).apply {
            setPadding(0, 0, 0, dp(8))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x55FFFFFF, 0xCC888C94.toInt()))
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF0B1D3A.toInt(), 0xFF3E6EA8.toInt(), 0xFF152A4C.toInt()))
            addView(pager, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(dots, LinearLayout.LayoutParams(-1, dp(24)))
            addView(dock, LinearLayout.LayoutParams(-1, dp(102)))
        })
    }

    override fun onResume() {
        super.onResume()
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val all = packageManager.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map { App(it.loadLabel(packageManager).toString(), it.activityInfo.packageName,
                it.activityInfo.name, gloss(it.loadIcon(packageManager))) }
            .sortedBy { it.name.lowercase() }
        val wanted = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        val main = wanted.mapNotNull { i ->
            val pkg = packageManager.resolveActivity(i, 0)?.activityInfo?.packageName
            all.firstOrNull { it.pkg == pkg }
        }.distinct()
        val docked = (main + (all - main.toSet())).take(4)
        rest = all - docked.toSet()
        dock.removeAllViews()
        dock.weightSum = 4f
        docked.forEach { dock.addView(cell(it), LinearLayout.LayoutParams(0, -2, 1f)) }
        fill()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        pager.go(0)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = pager.go(0)
}
