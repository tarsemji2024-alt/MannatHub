package com.mannatcommunication.hub

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.Spannable
import android.text.SpannableString
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.tabs.TabLayout
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DevicesActivity : AppCompatActivity() {

    private lateinit var store: DeviceStore
    private lateinit var etSearch: EditText
    private lateinit var tabs: TabLayout
    private lateinit var tvInfo: TextView
    private lateinit var selBar: View
    private lateinit var selCount: TextView
    private lateinit var recycler: RecyclerView
    private lateinit var adapter: DeviceAdapter

    private var cur = "IDU"

    private val xlsxMime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    // Save Excel to a place chosen by the user (long press on the title)
    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument(xlsxMime)
    ) { uri: Uri? ->
        if (uri != null) writeExport(uri)
    }

    // Save JSON backup
    private val backupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) writeBackup(uri)
    }

    // Pick a file to import (JSON backup or Excel)
    private val importLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) readImport(uri)
    }

    // Hub ke Backup/Import button se aane par seedha Share & Import sheet khule
    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        val exAct = intent?.getStringExtra("excel_action")
        if (exAct != null) {
            intent.removeExtra("excel_action")
            window.decorView.post {
                if (exAct == "share") shareFile(true) else importLauncher.launch(arrayOf("*/*"))
            }
        }
        if (intent?.getBooleanExtra("open_share", false) == true) {
            intent.removeExtra("open_share")
            window.decorView.post { showShareSheet() }
        }
        // Hub ke All Devices card ko long press karne par: Backup / Restore / Delete All
        val act = intent?.getStringExtra("dev_action")
        if (act != null) {
            intent.removeExtra("dev_action")
            window.decorView.post {
                when (act) {
                    "backup" -> startBackup()
                    "restore" -> {
                        Toast.makeText(this, "Choose a backup (.json) or Excel (.xlsx) file", Toast.LENGTH_SHORT).show()
                        importLauncher.launch(arrayOf("*/*"))
                    }
                    "delete_all" -> confirmDeleteAll()
                }
            }
        }
    }

    // ---------- list ko 2 baar neeche swipe (pull down) = scanner (Hub ka scanner khulta hai) ----------
    private val doubleSwipe = DoubleSwipe {
        startActivity(Intent(this, HubActivity::class.java).apply {
            putExtra("scan_now", true)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        })
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        doubleSwipe.onTouch(ev, true, !recycler.canScrollVertically(-1), 110 * resources.displayMetrics.density)
        return super.dispatchTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    // दूसरे फ़ोन का बदलाव आने पर सूची ताज़ा (Sync)
    private val syncReload = Runnable {
        store.reload()
        adapter.clearSelection()
        refresh()
    }

    override fun onDestroy() {
        SyncManager.get(this).removeUiListener(syncReload)
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SyncManager.get(this).addUiListener(syncReload)
        setContentView(R.layout.ad_activity_main)

        store = DeviceStore(this)
        etSearch = findViewById(R.id.etSearch)
        tabs = findViewById(R.id.tabs)
        tvInfo = findViewById(R.id.tvInfo)
        recycler = findViewById(R.id.recycler)

        selBar = findViewById(R.id.selBar)
        selCount = findViewById(R.id.selCount)
        adapter = DeviceAdapter(
            onClick = { rsn ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("RSN", rsn))
                Toast.makeText(this, "Copied: $rsn", Toast.LENGTH_SHORT).show()
            },
            onSelectionChanged = { n -> showSelection(n) }
        )
        findViewById<View>(R.id.selCancel).setOnClickListener { adapter.clearSelection() }
        findViewById<View>(R.id.selDelete).setOnClickListener { confirmDeleteSelected() }
        // चुनने के मोड में Back = चुनाव रद्द
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (adapter.hasSelection()) {
                    adapter.clearSelection()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        for (t in DeviceStore.TYPES) tabs.addTab(tabs.newTab().setTag(t))
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                cur = tab.tag as String
                adapter.clearSelection()
                refresh()
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = refresh()
        })

        // Long-press on the title -> save Excel file to a chosen place
        findViewById<TextView>(R.id.tvTitle).setOnLongClickListener {
            startExport()
            true
        }

        // Photo: double tap -> Share & Import card, long press -> Delete ALL
        val photoGestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onDoubleTap(e: MotionEvent): Boolean {
                showShareSheet()
                return true
            }
            override fun onLongPress(e: MotionEvent) {
                confirmDeleteAll()
            }
        })
        findViewById<ImageView>(R.id.ivPhoto).setOnTouchListener { v, event ->
            photoGestures.onTouchEvent(event)
            if (event.action == MotionEvent.ACTION_UP) v.performClick()
            true
        }

        styleTop()
        refresh()
    }

    // Search के साथ चौकोर WM बटन (बीच में एक लाइन जितनी जगह) और गोल कोने वाले IDU/STB/ODU
    private fun styleTop() {
        val d = resources.displayMetrics.density
        fun box(fill: Int, line: Int) = android.graphics.drawable.GradientDrawable().apply {
            setColor(fill); cornerRadius = 8 * d; setStroke((2 * d).toInt(), line)
        }
        (etSearch.parent as View).background = box(0xFF083344.toInt(), 0xFF22D3EE.toInt())
        val wm = findViewById<TextView>(R.id.btnWm)
        wm.background = box(0xFFF472B6.toInt(), 0xFFFBCFE8.toInt())
        wm.setOnClickListener { startActivity(Intent(this, MyWoActivity::class.java)) }

        tabs.setSelectedTabIndicatorHeight(0)
        for (i in 0 until tabs.tabCount) {
            val v = tabs.getTabAt(i)!!.view
            val on = android.graphics.drawable.StateListDrawable()
            on.addState(intArrayOf(android.R.attr.state_selected), box(0xFF3657A8.toInt(), Color.WHITE))
            on.addState(intArrayOf(), box(0xFF242633.toInt(), 0xFF55596B.toInt()))
            v.background = on
            (v.layoutParams as ViewGroup.MarginLayoutParams).setMargins((3 * d).toInt(), 0, (3 * d).toInt(), 0)
        }
    }

    override fun onResume() {
        super.onResume()
        store = DeviceStore(this)
        refresh()
    }

    private fun matches(rsn: String, q: String) = rsn.isNotEmpty() && (q.isEmpty() || rsn.uppercase().contains(q))

    private fun dateStamp(): String = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date())

    private fun refresh() {
        val q = etSearch.text.toString().trim().uppercase()

        for (i in 0 until tabs.tabCount) {
            val tab = tabs.getTabAt(i)!!
            val t = tab.tag as String
            val n = store.list(t).count { matches(it, q) }
            tab.text = "$t ($n)"
        }

        // Sr. No. = slot number, so numbers never shift when something is deleted
        val rows = ArrayList<Pair<Int, String>>()
        store.list(cur).forEachIndexed { i, rsn -> if (matches(rsn, q)) rows.add((i + 1) to rsn) }
        adapter.submit(rows, q)

        if (q.isEmpty()) {
            tvInfo.text = "Total ${store.count(cur)} devices"
        } else {
            val other = DeviceStore.TYPES.filter { it != cur && store.list(it).any { r -> matches(r, q) } }
            var m = "${rows.size} results in $cur"
            if (other.isNotEmpty()) m += " — also found in other tab: " + other.joinToString(", ")
            if (rows.isEmpty() && other.isEmpty()) m = "❌ This device is not in your list"
            tvInfo.text = m
        }
    }

    private fun selectTab(type: String) {
        val idx = DeviceStore.TYPES.indexOf(type)
        cur = type
        tabs.getTabAt(idx)?.select()
        refresh()
    }

    // ---------- Scan ----------
    private val showSeconds = 3   // how long the "added" card stays before the next scan opens
    private val ui = Handler(Looper.getMainLooper())

    private fun startScan() {
        val options = GmsBarcodeScannerOptions.Builder().enableAutoZoom().build()
        GmsBarcodeScanning.getClient(this, options).startScan()
            .addOnSuccessListener { barcode -> handleScan(barcode.rawValue ?: "") }
            .addOnCanceledListener { /* scanner closed - scanning stops */ }
            .addOnFailureListener { e ->
                if (!ScanErrors.isCancel(e)) Toast.makeText(this, "Scan failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    /**
     * Scan -> look in the lists first.
     *  - already there : show a card with RSN, barcode and Sr. No. (stays until you press a button)
     *  - new           : add it (first empty Sr. No.), show a card for a few seconds, then scan again
     */
    private fun handleScan(raw: String) {
        val rsn = store.extractRsn(raw)
        val type = rsn?.let { store.detectType(it) }
        if (rsn == null || type == null) {
            showUnknown(raw)
            return
        }
        val old = store.find(rsn)
        if (old.isNotEmpty()) {
            val (t, pos) = old[0]
            selectTab(t)
            showResultCard(rsn, t, pos, false)
            return
        }
        when (val r = store.add(type, rsn)) {
            is AddResult.Added -> {
                etSearch.setText("")
                selectTab(type)
                recycler.scrollToPosition(r.position - 1)
                showResultCard(rsn, type, r.position, true)
            }
            is AddResult.Exists -> showResultCard(rsn, r.type, r.position, false)
            AddResult.Empty -> {}
        }
    }

    private fun showResultCard(rsn: String, type: String, pos: Int, justAdded: Boolean) {
        val dlg = Dialog(this)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.setContentView(R.layout.ad_dialog_result)
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dlg.window?.setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)

        val emoji = dlg.findViewById<TextView>(R.id.resEmoji)
        val status = dlg.findViewById<TextView>(R.id.resStatus)
        val typeView = dlg.findViewById<TextView>(R.id.resType)
        val tvRsn = dlg.findViewById<TextView>(R.id.resRsn)
        val barcode = dlg.findViewById<ImageView>(R.id.resBarcode)
        val numLabel = dlg.findViewById<TextView>(R.id.resNumLabel)
        val num = dlg.findViewById<TextView>(R.id.resNum)
        val hint = dlg.findViewById<TextView>(R.id.resHint)
        val btnScan = dlg.findViewById<MaterialButton>(R.id.btnResScan)
        val btnClose = dlg.findViewById<TextView>(R.id.btnResClose)

        tvRsn.text = rsn
        typeView.text = type
        num.text = pos.toString()
        val bmp = makeBarcode(rsn, 900, 220)
        if (bmp != null) {
            barcode.setImageBitmap(bmp)
            barcode.visibility = View.VISIBLE
        }

        if (justAdded) {
            emoji.text = "✅"
            status.text = "New RSN added to your list"
            status.setTextColor(Color.parseColor("#22C55E"))
            numLabel.text = "Saved at Sr. No."
            btnScan.text = "📷 Scan next now"
            hint.visibility = View.VISIBLE
            var left = showSeconds
            val tick = object : Runnable {
                override fun run() {
                    if (left <= 0) {
                        dlg.dismiss()
                        startScan()
                        return
                    }
                    hint.text = "Next scan opens in $left s…"
                    left--
                    ui.postDelayed(this, 1000)
                }
            }
            ui.post(tick)
        } else {
            emoji.text = "✅"
            status.text = "This RSN is already in your list"
            status.setTextColor(Color.parseColor("#38BDF8"))
            numLabel.text = "Sr. No. (device number)"
            btnScan.text = "📷 Scan again"
            hint.visibility = View.GONE
        }

        dlg.setOnDismissListener { ui.removeCallbacksAndMessages(null) }
        btnScan.setOnClickListener {
            ui.removeCallbacksAndMessages(null)
            dlg.dismiss()
            startScan()
        }
        btnClose.setOnClickListener { dlg.dismiss() }
        dlg.show()
    }

    /** Makes a Code 128 barcode picture of the RSN (black bars on white). */
    private fun makeBarcode(text: String, w: Int, h: Int): Bitmap? {
        return try {
            val m = MultiFormatWriter().encode(text, BarcodeFormat.CODE_128, w, h)
            val px = IntArray(m.width * m.height)
            for (y in 0 until m.height) {
                for (x in 0 until m.width) {
                    px[y * m.width + x] = if (m.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.ARGB_8888)
        } catch (e: Exception) {
            null
        }
    }

    private fun showUnknown(raw: String) {
        AlertDialog.Builder(this)
            .setTitle("Device not recognised")
            .setMessage("Scanned:\n$raw\n\nNo IDU / STB / ODU serial number found in it.")
            .setPositiveButton("Scan again") { _, _ -> startScan() }
            .setNeutralButton("Choose manually") { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle("Add to which list?")
                    .setItems(DeviceStore.TYPES.toTypedArray()) { _, which ->
                        val t = DeviceStore.TYPES[which]
                        when (val r = store.add(t, raw)) {
                            is AddResult.Added -> {
                                selectTab(t)
                                Toast.makeText(this, "Saved in $t — Sr. No. ${r.position}", Toast.LENGTH_LONG).show()
                            }
                            is AddResult.Exists ->
                                Toast.makeText(this, "Already exists: in ${r.type}, Sr. No. ${r.position}", Toast.LENGTH_LONG).show()
                            AddResult.Empty -> {}
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- Share & Import card ----------
    private fun showShareSheet() {
        val dlg = BottomSheetDialog(this)
        val v = layoutInflater.inflate(R.layout.ad_sheet_share, null)
        dlg.setContentView(v)
        (v.parent as? View)?.setBackgroundColor(Color.TRANSPARENT)

        v.findViewById<TextView>(R.id.shSub).text = "HSP RSN  •  ${store.total()} devices  •  ${dateStamp()}"
        v.findViewById<TextView>(R.id.shIdu).text = "IDU\n${store.count("IDU")}"
        v.findViewById<TextView>(R.id.shStb).text = "STB\n${store.count("STB")}"
        v.findViewById<TextView>(R.id.shOdu).text = "ODU\n${store.count("ODU")}"

        v.findViewById<View>(R.id.btnShareExcel).setOnClickListener { dlg.dismiss(); shareFile(true) }
        v.findViewById<View>(R.id.btnBackupJson).setOnClickListener { dlg.dismiss(); shareJsonBackup() }
        v.findViewById<View>(R.id.btnImport).setOnClickListener {
            dlg.dismiss()
            Toast.makeText(this, "Choose a backup (.json) or Excel (.xlsx) file", Toast.LENGTH_SHORT).show()
            importLauncher.launch(arrayOf("*/*"))
        }
        v.findViewById<View>(R.id.btnShClose).setOnClickListener { dlg.dismiss() }

        dlg.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dlg.show()
    }

    private fun shareFile(excel: Boolean) {
        if (store.total() == 0) {
            Toast.makeText(this, "Nothing to share - the list is empty", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val date = dateStamp()
            val sheets = DeviceStore.TYPES.map { it to store.list(it).toList() }
            val dir = File(cacheDir, "shared")
            dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() }
            val ext = if (excel) "xlsx" else "html"
            val file = File(dir, "HSP RSN $date.$ext")
            FileOutputStream(file).use { out ->
                if (excel) ExcelExporter.write(out, sheets) else HtmlExporter.write(out, sheets, date)
            }
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = if (excel) xlsxMime else "text/html"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "Share HSP RSN"))
        } catch (e: Exception) {
            Toast.makeText(this, "Share failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- Share JSON Backup ----------
    private fun shareJsonBackup() {
        if (store.total() == 0) {
            Toast.makeText(this, "Nothing to back up - the list is empty", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val date = dateStamp()
            val dir = File(cacheDir, "shared")
            dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() }
            val file = File(dir, "HSP RSN Backup $date.json")
            FileOutputStream(file).use { out ->
                out.write(store.toJson().toByteArray(Charsets.UTF_8))
            }
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "Share JSON Backup"))
        } catch (e: Exception) {
            Toast.makeText(this, "Backup share failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- Backup (JSON) ----------
    private fun startBackup() {
        if (store.total() == 0) {
            Toast.makeText(this, "Nothing to back up - the list is empty", Toast.LENGTH_SHORT).show()
            return
        }
        backupLauncher.launch("HSP RSN Backup ${dateStamp()}.json")
    }

    private fun writeBackup(uri: Uri) {
        try {
            contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(store.toJson().toByteArray(Charsets.UTF_8))
            } ?: throw IllegalStateException("Cannot open the selected file")
            Toast.makeText(this, "Backup saved: ${store.total()} serial numbers", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Backup failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- Import (JSON backup or Excel) ----------
    private fun readImport(uri: Uri) {
        val bytes = try {
            contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (e: Exception) {
            null
        }
        var parsed: Map<String, List<String>>? = null
        if (bytes != null) {
            val isZip = bytes.size > 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
            parsed = if (isZip) {
                ExcelImporter.read(ByteArrayInputStream(bytes))?.let { store.normalize(it) }
            } else {
                store.parseBackup(String(bytes, Charsets.UTF_8))
            }
        }
        if (parsed == null) {
            Toast.makeText(this, "This is not a valid backup / Excel file", Toast.LENGTH_LONG).show()
            return
        }
        val p = parsed
        val f = DeviceStore.TYPES.map { t -> p[t]?.count { it.isNotEmpty() } ?: 0 }
        val c = DeviceStore.TYPES.map { store.count(it) }
        AlertDialog.Builder(this)
            .setTitle("Import this file?")
            .setMessage(
                "File:\nIDU: ${f[0]}\nSTB: ${f[1]}\nODU: ${f[2]}\nTotal: ${f.sum()}\n\n" +
                    "Current data (will be replaced):\nIDU: ${c[0]}\nSTB: ${c[1]}\nODU: ${c[2]}\nTotal: ${c.sum()}"
            )
            .setPositiveButton("Import") { _, _ ->
                store.replaceAll(p)
                etSearch.setText("")
                refresh()
                Toast.makeText(this, "Imported ${f.sum()} serial numbers", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---------- Excel save (long press on title) ----------
    private fun startExport() {
        if (store.total() == 0) {
            Toast.makeText(this, "Nothing to export - the list is empty", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "Choose where to save the Excel file", Toast.LENGTH_SHORT).show()
        exportLauncher.launch("HSP RSN ${dateStamp()}.xlsx")
    }

    private fun writeExport(uri: Uri) {
        try {
            val sheets = DeviceStore.TYPES.map { it to store.list(it).toList() }
            contentResolver.openOutputStream(uri)?.use { out ->
                ExcelExporter.write(out, sheets)
            } ?: throw IllegalStateException("Cannot open the selected file")
            Toast.makeText(this, "Exported ${store.total()} serial numbers to Excel", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun confirmDeleteAll() {
        val idu = store.count("IDU")
        val stb = store.count("STB")
        val odu = store.count("ODU")
        val total = idu + stb + odu
        if (total == 0) {
            Toast.makeText(this, "The list is already empty", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Delete ALL?")
            .setMessage("This will delete all serial numbers:\nIDU: $idu\nSTB: $stb\nODU: $odu\nTotal: $total\n\nThis cannot be undone.")
            .setPositiveButton("OK") { _, _ ->
                store.clearAll()
                etSearch.setText("")
                refresh()
                Toast.makeText(this, "All serial numbers deleted", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSelection(n: Int) {
        selBar.visibility = if (n > 0) View.VISIBLE else View.GONE
        selCount.text = "$n selected"
    }

    private fun confirmDeleteSelected() {
        val picked = adapter.selectedList()
        if (picked.isEmpty()) return
        AlertDialog.Builder(this)
            .setTitle("Delete ${picked.size} devices?")
            .setMessage("Remove them from $cur?\n(Their Sr. No. stay empty - the next new scan will take those numbers. All other numbers stay the same.)")
            .setPositiveButton("Delete") { _, _ ->
                picked.forEach { store.remove(cur, it) }
                adapter.clearSelection()
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}

class DeviceAdapter(
    private val onClick: (String) -> Unit,
    private val onSelectionChanged: (Int) -> Unit
) : RecyclerView.Adapter<DeviceAdapter.VH>() {

    private var rows: List<Pair<Int, String>> = emptyList()
    private var query = ""
    private val selected = LinkedHashSet<String>()

    fun submit(newRows: List<Pair<Int, String>>, q: String) {
        rows = newRows
        query = q
        // जो डिवाइस अब लिस्ट में नहीं रहे, उनका चुनाव हटाओ
        val before = selected.size
        selected.retainAll(newRows.map { it.second }.toSet())
        notifyDataSetChanged()
        if (selected.size != before) onSelectionChanged(selected.size)
    }

    fun hasSelection() = selected.isNotEmpty()
    fun selectedList(): List<String> = selected.toList()

    fun clearSelection() {
        if (selected.isEmpty()) return
        selected.clear()
        notifyDataSetChanged()
        onSelectionChanged(0)
    }

    private fun toggle(rsn: String) {
        if (!selected.remove(rsn)) selected.add(rsn)
        notifyDataSetChanged()
        onSelectionChanged(selected.size)
    }

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val num: TextView = v.findViewById(R.id.tvNum)
        val rsn: TextView = v.findViewById(R.id.tvRsn)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.ad_item_device, parent, false)
        return VH(v)
    }

    override fun getItemCount() = rows.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val (n, rsn) = rows[position]
        val on = selected.contains(rsn)
        h.num.text = if (on) "✔" else n.toString()
        h.num.setTextColor(if (on) Color.parseColor("#FF8A8A") else Color.WHITE)
        if (on) {
            h.itemView.setBackgroundResource(R.drawable.ad_row_bg_selected)
        } else {
            // रंग वही जो Red Data की गाँव-सूची में हैं (हर पंक्ति का अलग रंग)
            val pal = VillageUi.PALETTE[position % VillageUi.PALETTE.size]
            val bg = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR, intArrayOf(pal[0], pal[1])
            )
            bg.cornerRadius = 16f * h.itemView.resources.displayMetrics.density
            bg.setStroke(Math.round(h.itemView.resources.displayMetrics.density), 0xB3FFFFFF.toInt())
            h.itemView.background = bg
        }
        val sp = SpannableString(rsn)
        if (query.isNotEmpty()) {
            val p = rsn.uppercase().indexOf(query)
            if (p >= 0) {
                sp.setSpan(
                    BackgroundColorSpan(Color.parseColor("#FDE047")),
                    p, p + query.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                sp.setSpan(
                    ForegroundColorSpan(Color.BLACK),
                    p, p + query.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }
        h.rsn.text = sp
        // दबाकर रखो = चुनो; चुनने का मोड चालू हो तो एक टैप से और भी चुनो / हटाओ; वरना टैप = कॉपी
        h.itemView.setOnClickListener { if (selected.isNotEmpty()) toggle(rsn) else onClick(rsn) }
        h.itemView.setOnLongClickListener { toggle(rsn); true }
    }
}
