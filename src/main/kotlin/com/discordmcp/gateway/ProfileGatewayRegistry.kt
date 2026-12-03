package com.discordmcp.gateway

import com.discordmcp.config.AppConfig
import java.util.concurrent.ConcurrentHashMap

/** Lazily owns one completely independent Gateway session per configured bot profile. */
class ProfileGatewayRegistry(
    private val config: AppConfig,
    private val onClientCreated: (String, GatewayClient) -> Unit = { _, _ -> },
) {
    private val clients = ConcurrentHashMap<String, GatewayClient>()

    fun client(profile: String?): GatewayClient {
        val name = profile ?: "default"
        if (name !in config.botTokens) {
            val configured = config.botTokens.keys.sorted().joinToString().ifEmpty { "(none)" }
            throw IllegalArgumentException("Unknown profile '$name'. Configured profiles are: $configured.")
        }
        return clients.computeIfAbsent(name) { profileName ->
            // copy() makes the profile token the only credential used by this GatewayClient;
            // all connection/session/buffer state remains owned by that new client instance.
            val profileConfig = config.copy(botToken = config.botTokens.getValue(profileName))
            GatewayClient(profileConfig).also { onClientCreated(profileName, it) }
        }
    }

    fun shutdown() {
        clients.values.forEach { client -> runCatching { client.shutdown() } }
        clients.clear()
    }
}
