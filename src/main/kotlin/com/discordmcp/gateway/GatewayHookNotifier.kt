package com.discordmcp.gateway

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.headers
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.isSuccess
import io.ktor.http.contentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class HookSubscription(
    val profile: String,
    val url: String,
    val events: List<String>,
    val mentionOnly: Boolean = false,
    val includeContent: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
)

/** Implementation-specific HTTP event hook. It intentionally has no MCP protocol role. */
class GatewayHookNotifier(
    private val subscriptions: List<HookSubscription> = loadSubscriptions(),
    private val httpClient: HttpClient = HttpClient(CIO),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { encodeDefaults = false }
    private val botUserIds = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun onEvent(profile: String, event: BufferedEvent) {
        if (event.type == "READY") {
            (event.data as? JsonObject)?.get("user")?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
                ?.let { botUserIds[profile] = it }
        }
        subscriptions.filter { matches(it, profile, event, botUserIds[profile]) }.forEach { subscription ->
            val payload = buildPayload(profile, event, subscription.includeContent)
            scope.launch {
                runCatching {
                    val response = httpClient.post(subscription.url) {
                        contentType(ContentType.Application.Json)
                        headers { subscription.headers.forEach { (name, value) -> append(name, value) } }
                        setBody(json.encodeToString(payload))
                    }
                    check(response.status.isSuccess()) { "HTTP ${response.status.value}" }
                }.onFailure { error ->
                    // Never log a payload: it can contain message content when explicitly enabled.
                    System.err.println("[discord-mcp] Gateway hook delivery failed for profile '$profile': ${error.message}")
                }
            }
        }
    }

    fun close() = httpClient.close()

    companion object {
        private val parser = Json { ignoreUnknownKeys = true }

        fun loadSubscriptions(raw: String? = System.getenv("DISCORD_HOOK_SUBSCRIPTIONS")): List<HookSubscription> =
            raw?.takeIf { it.isNotBlank() }?.let {
                runCatching { parser.decodeFromString<List<HookSubscription>>(it) }
                    .onFailure { error -> System.err.println("[discord-mcp] Invalid DISCORD_HOOK_SUBSCRIPTIONS: ${error.message}") }
                    .getOrDefault(emptyList())
            } ?: emptyList()

        fun matches(subscription: HookSubscription, profile: String, event: BufferedEvent, botUserId: String?): Boolean {
            if (subscription.profile != profile || event.type !in subscription.events) return false
            if (!subscription.mentionOnly) return true
            if (botUserId == null) return false
            val mentions = (event.data as? JsonObject)?.get("mentions") as? kotlinx.serialization.json.JsonArray ?: return false
            return mentions.any { (it as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull == botUserId }
        }

        fun buildPayload(profile: String, event: BufferedEvent, includeContent: Boolean): JsonObject {
            val data = event.data as? JsonObject
            val ids = linkedMapOf<String, JsonElement>()
            fun copyId(output: String, vararg keys: String) {
                keys.asSequence().mapNotNull { data?.get(it)?.jsonPrimitive?.contentOrNull }.firstOrNull()
                    ?.let { ids[output] = JsonPrimitive(it) }
            }
            copyId("guildId", "guild_id", "guildId")
            copyId("channelId", "channel_id", "channelId")
            copyId("messageId", "message_id", "messageId")
            copyId("authorId", "author_id", "authorId")
            if (data?.get("author") is JsonObject) copyIdFrom(data["author"]!!.jsonObject, ids, "authorId", "id")
            if (data?.get("author") is JsonObject || data?.containsKey("content") == true) copyId("messageId", "id")
            return JsonObject(buildMap {
                put("type", JsonPrimitive(event.type)); put("profile", JsonPrimitive(profile))
                put("receivedAt", JsonPrimitive(event.receivedAtEpochMs)); put("ids", JsonObject(ids))
                if (includeContent) data?.get("content")?.jsonPrimitive?.contentOrNull?.let { put("content", JsonPrimitive(it)) }
            })
        }

        private fun copyIdFrom(source: JsonObject, ids: MutableMap<String, JsonElement>, output: String, key: String) {
            source[key]?.jsonPrimitive?.contentOrNull?.let { ids[output] = JsonPrimitive(it) }
        }
    }
}
