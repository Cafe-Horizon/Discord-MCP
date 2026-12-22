package com.discordmcp

import com.discordmcp.config.AppConfig
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ConfigTest {

    @Test
    fun lazyToolsIsEnabledWhenEnvIsUnset() {
        // The default only applies when DISCORD_MCP_LAZY_TOOLS is not set in the test environment.
        if (System.getenv("DISCORD_MCP_LAZY_TOOLS") != null) return
        assertTrue(AppConfig().lazyTools)
    }

    @Test
    fun lazyToolsCanBeDisabledExplicitly() {
        assertFalse(AppConfig(lazyTools = false).lazyTools)
    }
}
