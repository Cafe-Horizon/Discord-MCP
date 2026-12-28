package com.discordmcp

import com.discordmcp.config.AppConfig
import com.discordmcp.discord.DiscordHttpClient
import com.discordmcp.discord.EndpointExecutor
import com.discordmcp.discord.EndpointRegistry
import com.discordmcp.discord.EndpointSpec
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ProfileTest {

    @Test
    fun testBotTokensParsing() {
        val config = AppConfig(
            botTokens = mapOf("default" to "token1", "admin" to "token2")
        )
        assertEquals("token1", config.botTokens["default"])
        assertEquals("token2", config.botTokens["admin"])
    }

    @Test
    fun testValidAndInvalidProfileHandling() {
        val config = AppConfig(
            botToken = "default_token",
            botTokens = mapOf("default" to "default_token", "admin" to "admin_token")
        )
        val spec = EndpointRegistry.endpoints.first()
        
        runBlocking {
            // Invalid profile should trigger explicit error instead of falling back to default token
            val invalidResult = EndpointExecutor.call(
                spec = spec,
                client = com.discordmcp.discord.DiscordHttpClient(config),
                config = config,
                pathArgs = kotlinx.serialization.json.JsonObject(emptyMap()),
                queryArgs = kotlinx.serialization.json.JsonObject(emptyMap()),
                bodyObject = null,
                files = null,
                auditLogReason = null,
                authOverride = null,
                profile = "unknown_profile"
            )
            assertTrue(invalidResult.isError == true)
            val errorText = (invalidResult.content.first() as io.modelcontextprotocol.kotlin.sdk.types.TextContent).text
            assertTrue(errorText.contains("Unknown profile 'unknown_profile'"))
        }
    }

    // Regression test for the auth-guard bypass introduced in commit 6e82f9a: supplying a
    // *valid* profile name alongside an attacker-controlled authOverride must not let the
    // caller's own token through when DISCORD_MCP_ALLOW_AUTH_OVERRIDE is false. The guard must
    // reject authOverride unconditionally in that case, regardless of whether profile is set.
    @Test
    fun testAuthOverrideRejectedWithValidProfileWhenDisallowed() = runBlocking {
        val config = AppConfig(
            botToken = "default_token",
            botTokens = mapOf("default" to "default_token", "admin" to "admin_token"),
            allowAuthOverride = false,
        )
        val spec = EndpointRegistry.endpoints.first()

        val result = EndpointExecutor.call(
            spec = spec,
            client = DiscordHttpClient(config),
            config = config,
            pathArgs = JsonObject(emptyMap()),
            queryArgs = JsonObject(emptyMap()),
            bodyObject = null,
            files = null,
            auditLogReason = null,
            authOverride = "Bot attacker_controlled_token",
            profile = "admin",
        )

        assertTrue(result.isError == true, "authOverride must be rejected even when a valid profile is also supplied")
        val text = (result.content.first() as io.modelcontextprotocol.kotlin.sdk.types.TextContent).text
        assertTrue(text.contains("'authOverride' is disabled"))
    }

    @Test
    fun testAuthOverrideRejectedWithoutProfileWhenDisallowed() = runBlocking {
        val config = AppConfig(
            botToken = "default_token",
            botTokens = mapOf("default" to "default_token"),
            allowAuthOverride = false,
        )
        val spec = EndpointRegistry.endpoints.first()

        val result = EndpointExecutor.call(
            spec = spec,
            client = DiscordHttpClient(config),
            config = config,
            pathArgs = JsonObject(emptyMap()),
            queryArgs = JsonObject(emptyMap()),
            bodyObject = null,
            files = null,
            auditLogReason = null,
            authOverride = "Bot attacker_controlled_token",
            profile = null,
        )

        assertTrue(result.isError == true)
        val text = (result.content.first() as io.modelcontextprotocol.kotlin.sdk.types.TextContent).text
        assertTrue(text.contains("'authOverride' is disabled"))
    }

    @Test
    fun testAuthOverrideAllowedWithProfileWhenAllowed() = runBlocking {
        var receivedAuthHeader: String? = null
        val server = embeddedServer(CIO, port = 0) {
            routing {
                get("/test-auth-override") {
                    receivedAuthHeader = call.request.header("Authorization")
                    call.respondText(
                        text = """{"ok": true}""",
                        contentType = io.ktor.http.ContentType.Application.Json,
                        status = io.ktor.http.HttpStatusCode.OK,
                    )
                }
            }
        }
        server.start(wait = false)
        val serverPort = server.engine.resolvedConnectors().first().port

        val config = AppConfig(
            apiBaseUrl = "http://127.0.0.1:$serverPort",
            botToken = "default_token",
            botTokens = mapOf("default" to "default_token", "admin" to "admin_token"),
            allowAuthOverride = true,
        )
        val client = DiscordHttpClient(config)
        val spec = EndpointSpec(
            operationId = "test_auth_override",
            method = "GET",
            path = "/test-auth-override",
            authType = "bot",
        )

        val result = EndpointExecutor.call(
            spec = spec,
            client = client,
            config = config,
            pathArgs = JsonObject(emptyMap()),
            queryArgs = JsonObject(emptyMap()),
            bodyObject = null,
            files = null,
            auditLogReason = null,
            authOverride = "Bot caller_supplied_token",
            profile = "admin",
        )

        server.stop(500, 1000)
        client.close()

        assertFalse(result.isError == true)
        assertEquals("Bot caller_supplied_token", receivedAuthHeader)
    }
}
