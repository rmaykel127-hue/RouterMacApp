package com.maykel.routermac.device

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.maykel.routermac.R
import java.text.DateFormat
import java.util.Date

class HistoryActivity : AppCompatActivity() {
    private lateinit var historyStore: DeviceHistoryStore
    private lateinit var list: LinearLayout
    private lateinit var empty: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.historyRoot)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        historyStore = DeviceHistoryStore(this)
        list = findViewById(R.id.historyItems)
        empty = findViewById(R.id.historyEmpty)
        findViewById<MaterialButton>(R.id.backButton).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.clearHistoryButton).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Borrar historial local")
                .setMessage("Se eliminarán los dispositivos observados guardados en este teléfono.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Borrar") { _, _ ->
                    historyStore.clear()
                    render()
                }
                .show()
        }
        render()
    }

    private fun render() {
        list.removeAllViews()
        val entries = historyStore.history()
        empty.visibility = if (entries.isEmpty()) View.VISIBLE else View.GONE
        val dateFormat = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        entries.forEach { entry ->
            val row = LayoutInflater.from(this).inflate(R.layout.item_history, list, false)
            row.findViewById<TextView>(R.id.historyName).text = entry.name ?: "Dispositivo observado"
            row.findViewById<TextView>(R.id.historyAddresses).text = buildString {
                append("IP  ${entry.ipAddress}")
                append("   ·   MAC  ${entry.macAddress ?: "no disponible"}")
            }
            row.findViewById<TextView>(R.id.historyTimes).text =
                "Primera vez: ${dateFormat.format(Date(entry.firstSeenAt))}\nÚltima vez observado: ${dateFormat.format(Date(entry.lastSeenAt))}"
            list.addView(row)
        }
    }
}
