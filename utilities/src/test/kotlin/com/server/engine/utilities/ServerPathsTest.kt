package com.server.engine.utilities

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.nio.file.Path

class ServerPathsTest {

    private val cwd = Path.of("").toAbsolutePath().normalize()

    @Test
    fun `system property wins over env`() {
        val prop = cwd.resolve("from-prop")
        assertEquals(prop, ServerPaths.resolveDataDir(prop.toString(), cwd.resolve("from-env").toString()))
    }

    @Test
    fun `env used when property missing or blank`() {
        val env = cwd.resolve("from-env")
        assertEquals(env, ServerPaths.resolveDataDir(null, env.toString()))
        assertEquals(env, ServerPaths.resolveDataDir("  ", env.toString()))
    }

    @Test
    fun `defaults to working directory`() {
        assertEquals(cwd, ServerPaths.resolveDataDir(null, null))
        assertEquals(cwd, ServerPaths.resolveDataDir("", ""))
    }

    @Test
    fun `relative paths resolve against working directory`() {
        assertEquals(cwd.resolve("data"), ServerPaths.resolveDataDir("data", null))
    }

    @Test
    fun `sub directories hang off the data dir`() {
        val data = ServerPaths.dataDir
        assertEquals(data.resolve("world").resolve("vms"), ServerPaths.vmsDir)
        assertEquals(data.resolve("keys"), ServerPaths.keysDir)
        assertEquals(data.resolve("world").resolve("assets"), ServerPaths.assetsDir)
    }
}
