package com.livephoto.viewer.model

/**
 * Represents a local LivePhoto server discovered via mDNS/NSD, UDP broadcast, or manual entry.
 */
data class DiscoveredServer(
    val host: String,
    val port: Int,
    val name: String = "LivePhoto PC",
    val isManual: Boolean = false
) {
    val httpBaseUrl: String get() = "http://$host:$port"
    val wsUrl: String get() = "ws://$host:$port/ws"
    val displayAddress: String get() = "$host:$port"
}

/**
 * Represents a photo update pushed from the PC server.
 */
data class PhotoUpdate(
    val filename: String,
    val imageUrl: String,
    val thumbUrl: String = imageUrl,
    val timestamp: Long = System.currentTimeMillis()
)

data class MetaSection(
    val title: String,
    val content: String
)

data class PhotoMetadata(
    val exists: Boolean,
    val name: String,
    val filename: String,
    val raw: String,
    val sections: List<MetaSection>
)

/**
 * Connection lifecycle states for the live photo viewer.
 */
sealed interface ConnectionState {
    data object Searching : ConnectionState
    data class Connecting(val server: DiscoveredServer) : ConnectionState
    data class Connected(val server: DiscoveredServer) : ConnectionState
    data class Reconnecting(val server: DiscoveredServer, val attempt: Int, val reason: String?) : ConnectionState
    data class Error(val message: String) : ConnectionState
}
