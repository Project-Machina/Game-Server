package com.server.engine.utilities

import java.nio.file.Path

/**
 * Locations of the server's on-disk data (world saves, RSA keys, assets).
 *
 * Everything lives under one data directory, resolved in this order:
 *  1. the `machina.data.dir` system property
 *  2. the `MACHINA_DATA_DIR` environment variable
 *  3. the current working directory
 *
 * `./gradlew :application:run` sets the working directory to the repo root, so by
 * default data goes to the git-ignored `world/` and `keys/` folders there.
 */
object ServerPaths {

    const val DATA_DIR_PROPERTY = "machina.data.dir"
    const val DATA_DIR_ENV = "MACHINA_DATA_DIR"

    val dataDir: Path by lazy {
        resolveDataDir(System.getProperty(DATA_DIR_PROPERTY), System.getenv(DATA_DIR_ENV))
    }

    val worldDir: Path get() = dataDir.resolve("world")
    val vmsDir: Path get() = worldDir.resolve("vms")
    val assetsDir: Path get() = worldDir.resolve("assets")
    val keysDir: Path get() = dataDir.resolve("keys")

    fun resolveDataDir(property: String?, env: String?): Path {
        val configured = property?.takeIf { it.isNotBlank() } ?: env?.takeIf { it.isNotBlank() }
        return Path.of(configured ?: "").toAbsolutePath().normalize()
    }
}
