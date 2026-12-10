package com.maykel.routermac

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.textfield.TextInputEditText
import com.maykel.routermac.device.DeviceHistoryStore
import com.maykel.routermac.device.HistoryActivity
import com.maykel.routermac.network.AndroidNetworkInspector
import com.maykel.routermac.network.AndroidStandardProtocolDiscovery
import com.maykel.routermac.network.DeviceStatusCounts
import com.maykel.routermac.network.DiscoveryReport
import com.maykel.routermac.network.LocalNetworkScanner
import com.maykel.routermac.network.NetworkSnapshot
import com.maykel.routermac.network.statusDescription
import com.maykel.routermac.ui.DeviceFilter
import com.maykel.routermac.ui.DeviceListAdapter
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var inspector: AndroidNetworkInspector
    private lateinit var scanner: LocalNetworkScanner
    private lateinit var historyStore: DeviceHistoryStore
    private lateinit var networkState: TextView
    private lateinit var gatewayValue: TextView
    private lateinit var subnetValue: TextView
    private lateinit var scanNote: TextView
    private lateinit var countLabel: TextView
    private lateinit var emptyLabel: TextView
    private lateinit var refreshButton: MaterialButton
    private lateinit var adapter: DeviceListAdapter
    private var latestReport: DiscoveryReport? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.mainRoot)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        inspector = AndroidNetworkInspector(this)
        scanner = LocalNetworkScanner(protocolDiscovery = AndroidStandardProtocolDiscovery(this))
        historyStore = DeviceHistoryStore(this)
        networkState = findViewById(R.id.networkState)
        gatewayValue = findViewById(R.id.gatewayValue)
        subnetValue = findViewById(R.id.subnetValue)
        scanNote = findViewById(R.id.scanNote)
        countLabel = findViewById(R.id.countLabel)
        emptyLabel = findViewById(R.id.emptyLabel)
        refreshButton = findViewById(R.id.refreshButton)

        adapter = DeviceListAdapter(::showDeviceDetails)
        findViewById<RecyclerView>(R.id.devicesList).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
            isNestedScrollingEnabled = false
        }
        configureFilters(findViewById(R.id.filterChips))
        findViewById<TextInputEditText>(R.id.searchField).doAfterTextChanged {
            adapter.setQuery(it?.toString().orEmpty())
            updateEmptyMessage()
        }
        refreshButton.setOnClickListener { refreshNetwork() }
        findViewById<MaterialButton>(R.id.historyButton).setOnClickListener {
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.legacyButton).setOnClickListener {
            val gateway = inspector.currentNetwork().gateway
            startActivity(Intent(this, LegacyCgiActivity::class.java).apply {
                putExtra(LegacyCgiActivity.EXTRA_ROUTER_GATEWAY, gateway)
            })
        }
        refreshNetwork()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun configureFilters(group: ChipGroup) {
        val options = listOf(
            DeviceFilter.ALL to "Todos",
            DeviceFilter.RESPONDED to "Con respuesta",
            DeviceFilter.OFFLINE to "Fuera de línea",
            DeviceFilter.UNKNOWN to "Sin confirmar",
        )
        options.forEachIndexed { index, (filter, label) ->
            val chip = Chip(this).apply {
                id = View.generateViewId()
                text = label
                isCheckable = true
                isChecked = index == 0
                isChipIconVisible = false
            }
            group.addView(chip)
            chip.setOnClickListener {
                adapter.setFilter(filter)
                updateEmptyMessage()
            }
        }
    }

    private fun refreshNetwork() {
        refreshButton.isEnabled = false
        refreshButton.text = "Buscando en la red…"
        emptyLabel.visibility = View.VISIBLE
        scanNote.visibility = View.GONE
        adapter.submit(emptyList())
        latestReport = null

        val snapshot = inspector.currentNetwork()
        showNetwork(snapshot)
        if (!snapshot.hasUsableIpv4Subnet) {
            countLabel.text = "DISPOSITIVOS · 0"
            emptyLabel.text = if (snapshot.wifiConnected) {
                "Android no expuso una subred IPv4 escaneable para esta conexión."
            } else {
                "Conéctate a una red Wi‑Fi para iniciar el descubrimiento local."
            }
            refreshButton.isEnabled = true
            refreshButton.text = "Volver a comprobar"
            return
        }

        emptyLabel.text = "Comprobando hosts de la subred. Los equipos que no respondan pueden seguir conectados."
        worker.execute {
            val report = runCatching { scanner.scan(snapshot) }.getOrElse {
                DiscoveryReport(
                    network = snapshot,
                    devices = emptyList(),
                    scannedHosts = 0,
                    wasRangeLimited = false,
                    completedAtEpochMillis = System.currentTimeMillis(),
                    warning = "No se pudo completar la búsqueda local.",
                )
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                latestReport = report
                val newlyObserved = historyStore.record(report.devices, report.completedAtEpochMillis)
                adapter.submit(report.devices, newlyObserved)
                val counts = DeviceStatusCounts.from(report.devices)
                countLabel.text = "DISPOSITIVOS · ${counts.online} EN LÍNEA · ${counts.offline} FUERA DE LÍNEA · ${counts.unknown} SIN CONFIRMAR"
                scanNote.text = buildString {
                    append(report.warning ?: "Hallazgos locales de mejor esfuerzo. La tabla ARP y las respuestas pueden estar incompletas.")
                    if (report.wasRangeLimited) append(" Se revisó una parte de la subred por su tamaño.")
                    append(" MAC y fabricante pueden no estar disponibles.")
                }
                scanNote.visibility = View.VISIBLE
                refreshButton.isEnabled = true
                refreshButton.text = "Actualizar búsqueda"
                updateEmptyMessage()
            }
        }
    }

    private fun showNetwork(snapshot: NetworkSnapshot) {
        networkState.text = when {
            !snapshot.wifiConnected -> "SIN CONEXIÓN WI‑FI ACTIVA"
            snapshot.gateway != null -> "WI‑FI CONECTADA · PUERTA DE ENLACE DETECTADA"
            else -> "WI‑FI CONECTADA · PUERTA DE ENLACE NO DISPONIBLE"
        }
        gatewayValue.text = "Puerta de enlace: ${snapshot.gateway ?: "no disponible"}"
        subnetValue.text = "Subred: ${snapshot.subnetCidr ?: "no disponible"}"
    }

    private fun showDeviceDetails(device: com.maykel.routermac.network.DeviceRecord) {
        val message = buildString {
            append("IP: ${device.ipAddress}\n")
            append("MAC: ${device.macAddress ?: "no disponible"}\n")
            append("Fabricante: ${device.manufacturer ?: "desconocido"}\n")
            append("Estado: ${device.statusDescription()}\n\n")
            append("Este router aún no tiene un adaptador autenticado que permita confirmar el bloqueo.")
        }
        AlertDialog.Builder(this)
            .setTitle(device.name ?: "Dispositivo ${device.ipAddress}")
            .setMessage(message)
            .setPositiveButton("Entendido", null)
            .show()
    }

    private fun updateEmptyMessage() {
        val report = latestReport ?: return
        val shown = adapter.itemCount
        emptyLabel.visibility = if (shown == 0) View.VISIBLE else View.GONE
        if (shown == 0) {
            emptyLabel.text = if (report.devices.isEmpty()) {
                "No se recibieron respuestas. Esto no demuestra que la red esté vacía."
            } else {
                "No hay dispositivos que coincidan con la búsqueda o el filtro."
            }
        }
    }
}
