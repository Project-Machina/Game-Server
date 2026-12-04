package com.server.engine.network.test

import com.server.engine.utilities.ServerPaths
import org.junit.jupiter.api.Test

class FileToNettyBuffer {

    fun `test size of npc file to netty packet`() {
        val file = ServerPaths.assetsDir.resolve("gameframe.fxml").toFile()
        //val text = file.readText(Charset.forName("CP1252"))
        println(file.readBytes().size)

    }

}