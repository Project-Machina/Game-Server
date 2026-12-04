package com.server.engine.game.world

import java.util.concurrent.ThreadLocalRandom

class InternetProtocolManager {

    /** Every address in use, whether generated here or assigned by hand. */
    val reservedAddresses = mutableSetOf<String>()

    fun reserveAddress() : String {
        var address: String
        do {
            address = generateAddress()
        } while(!reservedAddresses.add(address))
        return address
    }

    private fun generateAddress() : String {
        // current() belongs to the calling thread, so it is fetched per call.
        val random = ThreadLocalRandom.current()
        return List(4) { random.nextInt(256) }.joinToString(".")
    }

}
