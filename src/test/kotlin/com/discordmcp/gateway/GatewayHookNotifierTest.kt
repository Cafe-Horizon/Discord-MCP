package com.discordmcp.gateway

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

class GatewayHookNotifierTest {
    private fun messageEvent() = BufferedEvent(
        seq = 7,
        type = "MESSAGE_CREATE",
        receivedAtEpochMs = 1234,
        data = buildJsonObject {
            put("id", "message-1")
            put("guild_id", "guild-1")
            put("channel_id", "channel-1")
            put("content", "private message text")
            putJsonObject("author") { put("id", "author-1") }
            putJsonArray("mentions") { add(buildJsonObject { put("id", "bot-1") }) }
        },
    )

    @Test
    fun subscriptionMatchingUsesExactEventProfileAndMention() {
        val subscription = HookSubscription("admin", "https://example.invalid/hook", listOf("MESSAGE_CREATE"), mentionOnly = true)
        val event = messageEvent()
        assertTrue(GatewayHookNotifier.matches(subscription, "admin", event, "bot-1"))
        assertFalse(GatewayHookNotifier.matches(subscription, "default", event, "bot-1"))
        assertFalse(GatewayHookNotifier.matches(subscription.copy(events = listOf("MESSAGE_UPDATE")), "admin", event, "bot-1"))
        assertFalse(GatewayHookNotifier.matches(subscription, "admin", event, "another-bot"))
        assertFalse(GatewayHookNotifier.matches(subscription, "admin", event, null))
    }

    @Test
    fun payloadExtractsIdsAndOnlyIncludesContentWhenEnabled() {
        val event = messageEvent()
        val withoutContent = GatewayHookNotifier.buildPayload("admin", event, includeContent = false)
        assertEquals("MESSAGE_CREATE", withoutContent["type"]!!.jsonPrimitive.content)
        assertEquals("admin", withoutContent["profile"]!!.jsonPrimitive.content)
        assertEquals("guild-1", withoutContent["ids"]!!.jsonObject["guildId"]!!.jsonPrimitive.content)
        assertEquals("channel-1", withoutContent["ids"]!!.jsonObject["channelId"]!!.jsonPrimitive.content)
        assertEquals("message-1", withoutContent["ids"]!!.jsonObject["messageId"]!!.jsonPrimitive.content)
        assertEquals("author-1", withoutContent["ids"]!!.jsonObject["authorId"]!!.jsonPrimitive.content)
        assertNull(withoutContent["content"])

        val withContent = GatewayHookNotifier.buildPayload("admin", event, includeContent = true)
        assertEquals("private message text", withContent["content"]!!.jsonPrimitive.content)
    }
}
