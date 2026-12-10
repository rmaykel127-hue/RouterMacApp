package com.maykel.routermac.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.maykel.routermac.R
import com.maykel.routermac.network.DeviceRecord
import com.maykel.routermac.network.DeviceDataSource
import com.maykel.routermac.network.DeviceStatus
import com.maykel.routermac.network.Presence
import com.maykel.routermac.network.stableIdentity
import com.maykel.routermac.network.statusDescription

class DeviceListAdapter(
    private val onDeviceSelected: (DeviceRecord) -> Unit,
) : RecyclerView.Adapter<DeviceListAdapter.DeviceViewHolder>() {
    private var allDevices: List<DeviceRecord> = emptyList()
    private var visibleDevices: List<DeviceRecord> = emptyList()
    private var query: String = ""
    private var filter: DeviceFilter = DeviceFilter.ALL
    private var newlyDiscovered: Set<String> = emptySet()

    fun submit(devices: List<DeviceRecord>, newIdentities: Set<String> = emptySet()) {
        allDevices = devices
        newlyDiscovered = newIdentities
        applyFilter()
    }

    fun setQuery(value: String) {
        query = value.trim()
        applyFilter()
    }

    fun setFilter(value: DeviceFilter) {
        filter = value
        applyFilter()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DeviceViewHolder =
        DeviceViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_device, parent, false),
            onDeviceSelected,
        )

    override fun onBindViewHolder(holder: DeviceViewHolder, position: Int) =
        holder.bind(
            visibleDevices[position],
            visibleDevices[position].stableIdentity()?.let(newlyDiscovered::contains) == true,
        )

    override fun getItemCount(): Int = visibleDevices.size

    private fun applyFilter() {
        visibleDevices = allDevices.filter { device ->
            val filterMatches = when (filter) {
                DeviceFilter.ALL -> true
                DeviceFilter.RESPONDED -> device.status == DeviceStatus.ONLINE ||
                    (device.status == DeviceStatus.UNKNOWN && device.presence == Presence.RESPONDED)
                DeviceFilter.OFFLINE -> device.status == DeviceStatus.OFFLINE
                DeviceFilter.UNKNOWN -> device.status == DeviceStatus.UNKNOWN &&
                    device.presence == Presence.UNKNOWN
            }
            val searchText = listOfNotNull(device.name, device.ipAddress, device.macAddress, device.manufacturer)
                .joinToString(" ")
            filterMatches && searchText.contains(query, ignoreCase = true)
        }
        notifyDataSetChanged()
    }

    class DeviceViewHolder(
        itemView: View,
        private val onDeviceSelected: (DeviceRecord) -> Unit,
    ) : RecyclerView.ViewHolder(itemView) {
        private val name: TextView = itemView.findViewById(R.id.deviceName)
        private val ip: TextView = itemView.findViewById(R.id.deviceIp)
        private val meta: TextView = itemView.findViewById(R.id.deviceMeta)
        private val state: TextView = itemView.findViewById(R.id.deviceState)
        private val blockButton: Button = itemView.findViewById(R.id.deviceBlockButton)

        fun bind(device: DeviceRecord, isNew: Boolean) {
            name.text = device.name ?: "Dispositivo ${device.ipAddress.substringAfterLast('.')}"
            ip.text = "IP  ${device.ipAddress}"
            meta.text = buildList {
                add("MAC  ${device.macAddress ?: "No disponible en Android"}")
                add("Fabricante  ${device.manufacturer ?: "Desconocido"}")
                val sources = device.observations.map { it.source }.distinct().map(::sourceLabel)
                if (sources.isNotEmpty()) add("Fuentes  ${sources.joinToString(", ")}")
            }.joinToString("   ·   ")
            val observation = device.statusDescription()
            state.text = if (isNew) "NUEVO · $observation" else observation
            blockButton.isEnabled = false
            blockButton.text = "Bloqueo no disponible para este router"
            blockButton.setOnClickListener(null)
            itemView.setOnClickListener { onDeviceSelected(device) }
        }

        private fun sourceLabel(source: DeviceDataSource): String = when (source) {
            DeviceDataSource.LAN -> "LAN"
            DeviceDataSource.DHCP -> "DHCP"
            DeviceDataSource.WLAN -> "WLAN"
            DeviceDataSource.TOPOLOGY -> "Topology"
            DeviceDataSource.REACHABILITY_PROBE -> "Sonda de alcance"
            DeviceDataSource.ARP_NEIGHBOR_TABLE -> "ARP"
            DeviceDataSource.MDNS -> "mDNS"
            DeviceDataSource.SSDP -> "SSDP"
        }

    }
}

enum class DeviceFilter { ALL, RESPONDED, OFFLINE, UNKNOWN }
