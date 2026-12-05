package com.server.engine.game.entity.vms.components.vevents

import com.server.engine.game.components.ComponentFactory
import com.server.engine.utilities.double
import com.server.engine.utilities.int
import com.server.engine.utilities.long
import com.server.engine.utilities.string
import java.time.Instant
import java.util.*
import kotlinx.serialization.json.*

class SystemLog(
    source: String,
    message: String,
    hiddenVersion: Double = 0.0,
    timestamp: Long = Instant.now().epochSecond
) : EventComponent {

    var source: String = source
       private set
    var message: String = message
        private set
    var hiddenVersion: Double = hiddenVersion
        private set
    var timestamp: Long = timestamp
        private set

    var logId: Int = -1

    /** Stable identity across id reuse: a pending hide names this, never the slot number. */
    var uuid: String = UUID.randomUUID().toString()
        private set

    /** Hiding again never makes a log easier to find. */
    fun hide(version: Double) {
        this.hiddenVersion = maxOf(hiddenVersion, version)
    }

    override fun save(): JsonObject {
        return buildJsonObject {
            put("uuid", uuid)
            put("logId", logId)
            put("source", source)
            put("message", message)
            put("hiddenVersion", hiddenVersion)
            put("timestamp", timestamp)
        }
    }

    override fun load(json: JsonObject) {
        // Old saves carry no uuid; the log keeps a fresh one from here on.
        if(json.containsKey("uuid")) {
            uuid = json.string("uuid")
        }
        if(json.containsKey("logId")) {
            logId = json.int("logId")
        }
        if(json.containsKey("source")) {
            source = json.string("source")
        }
        if(json.containsKey("message")) {
            message = json.string("message")
        }
        if(json.containsKey("hiddenVersion")) {
            hiddenVersion = json.double("hiddenVersion")
        }
        if(json.containsKey("timestamp")) {
            timestamp = json.long("timestamp")
        }
    }


    companion object : ComponentFactory<SystemLog> {
        val NULL_LOG = create()
        override fun create(): SystemLog {
            return SystemLog("", "")
        }
    }

}