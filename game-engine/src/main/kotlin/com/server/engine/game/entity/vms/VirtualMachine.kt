package com.server.engine.game.entity.vms

import com.server.engine.dispatchers.GameDispatcher
import com.server.engine.game.components.ComponentManager
import com.server.engine.game.components.addComponents
import com.server.engine.game.components.dropUnsaved
import com.server.engine.game.components.loadSavedComponents
import com.server.engine.game.entity.TickingEntity
import com.server.engine.game.entity.vms.VirtualMachine.Companion.remove
import com.server.engine.game.entity.vms.accounts.SystemAccountComponent
import com.server.engine.game.entity.vms.commands.CommandManager
import com.server.engine.game.entity.vms.components.NetworkCardComponent
import com.server.engine.game.entity.vms.components.connection.ConnectionComponent
import com.server.engine.game.entity.vms.components.hdd.HardDriveComponent
import com.server.engine.game.entity.vms.components.hdd.StorageRackComponent
import com.server.engine.game.entity.vms.components.motherboard.MotherboardComponent
import com.server.engine.game.entity.vms.components.vevents.SystemLogsComponent
import com.server.engine.game.entity.vms.events.SystemOutput
import com.server.engine.game.entity.vms.processes.VirtualProcessComponent
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.component
import com.server.engine.game.entity.vms.software.VirtualSoftware.Companion.has
import com.server.engine.game.entity.vms.software.component.ProcessOwnerComponent
import com.server.engine.game.world.GameWorld
import com.server.engine.utilities.inject
import com.xenomachina.argparser.SystemExitException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.json.*
import java.io.StringWriter
import java.util.*
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.reflect.KClass

class VirtualMachine private constructor(id: UUID = UUID.randomUUID()) : ComponentManager<VMComponent>, TickingEntity {

    private val world: GameWorld by inject()
    private val _components = mutableMapOf<KClass<*>, VMComponent>()

    var id: UUID = id
        private set

    val address: String get() = world.vmToAddress[this] ?: "localhost"

    val components: Map<KClass<*>, VMComponent> get() = _components

    var name: String = "Virtual Machine"

    /** Counts [requestResync] calls. A component that sends on change compares it with the last count it served. */
    var resyncRequests: Int = 0
        private set

    /** A new observer needs the full state: on the next tick, everything normally sent on change is sent again. */
    fun requestResync() {
        resyncRequests++
    }

    fun executeCommand(name: String, vararg args: String) {
        systemCalls.tryEmit(SystemCall(name, arrayOf(*args), false))
    }

    fun init(hasLogs: Boolean = true) {
        with(ConnectionComponent(this))
        with(NetworkCardComponent())
        with(MotherboardComponent())
        with(StorageRackComponent())
        with(HardDriveComponent())
        with(CommandManager())
        with(SystemAccountComponent())
        if (hasLogs) {
            with(SystemLogsComponent())
        }
        with(VirtualProcessComponent())

        systemCalls.onEach { runSystemCall(it) }.launchIn(GameDispatcher)
    }

    val systemCalls = MutableSharedFlow<SystemCall>(
        extraBufferCapacity = 255,
        onBufferOverflow = BufferOverflow.DROP_LATEST
    )

    val systemOutput = MutableSharedFlow<SystemOutput<*>>(
        extraBufferCapacity = Short.MAX_VALUE.toInt(),
        onBufferOverflow = BufferOverflow.DROP_LATEST
    )

    /** The command boundary: whatever a command throws, this VM keeps accepting the next one. */
    private suspend fun runSystemCall(call: SystemCall) {
        val command = call.name.take(MAX_COMMAND_NAME)
        try {
            dispatch(call)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SystemExitException) {
            // Argument errors and --help: the parser writes the text meant for the user.
            val text = StringWriter().also { e.printUserMessage(it, command, USAGE_COLUMNS) }
            refuse(text.toString().trim(), "Usage")
        } catch (e: NumberFormatException) {
            refuse("$command: expected a number. Try '$command --help'.", "Usage")
        } catch (e: IndexOutOfBoundsException) {
            refuse("$command: missing or malformed argument. Try '$command --help'.", "Usage")
        } catch (e: Throwable) {
            // Arguments are left out of the log because they can carry passwords.
            commandLog.log(Level.SEVERE, "Command '$command' failed on VM '$name' at $address ($id)", e)
            refuse("$command: the command could not be executed.", "Command Failed")
        }
    }

    private suspend fun dispatch(call: SystemCall) {
        if (!has<CommandManager>()) return
        val manager = component<CommandManager>()
        if (call.isRemote && has<ConnectionComponent>()) {
            val con = component<ConnectionComponent>()
            val remoteVM = con.remoteVM
            if (con.remoteAddress.value != "localhost" && remoteVM != null) {
                manager.execute(call.args, this, remoteVM)
            }
        } else {
            manager.execute(call.args, this)
        }
    }

    private suspend fun refuse(message: String, title: String) {
        // Alert strings carry a one-byte length on the wire.
        alert(message.take(MAX_ALERT_LENGTH), title)
    }

    override fun addComponent(component: VMComponent): ComponentManager<VMComponent> {
        _components.putIfAbsent(component::class, component)
        return this
    }

    override fun removeComponent(kclass: KClass<out VMComponent>): ComponentManager<VMComponent> {
        _components.remove(kclass)
        return this
    }

    override fun hasComponent(kclass: KClass<out VMComponent>): Boolean {
        return _components.containsKey(kclass)
    }

    override fun saveComponents(): JsonObject {
        return buildJsonObject {
            put("uuid", id.toString())
            put("name", name)
            putJsonArray("components") { addComponents(components.values) }
        }
    }

    override fun loadComponents(json: JsonObject) {
        id = UUID.fromString(json["uuid"]!!.jsonPrimitive.content)
        json["name"]?.jsonPrimitive?.content?.let { name = it }
        val savedTypes = loadSavedComponents<VMComponent>(json) { putComponent(it) }
        dropUnsaved(_components, savedTypes)
        reconcileProcessOwners()
    }

    /**
     * A process the table could not restore (pid out of range or duplicated) left its software's
     * ProcessOwner pointing at nothing, which would report it running forever and make a later
     * install refuse it. After the table is loaded, every link with no process behind it is broken.
     */
    private fun reconcileProcessOwners() {
        if (!has<HardDriveComponent>() || !has<VirtualProcessComponent>()) return
        val livePids = component<VirtualProcessComponent>().activeProcesses.keys
        for (software in component<HardDriveComponent>().softwares.values) {
            if (!software.has<ProcessOwnerComponent>()) continue
            val owner = software.component<ProcessOwnerComponent>()
            if (owner.pid != -1 && owner.pid !in livePids) {
                loadLog.warning("Dropping the process link of ${software.fullName} (pid ${owner.pid}): no restored process.")
                owner.pid = -1
            }
        }
    }

    override suspend fun onTick() {
        components.values.forEach { it.onTick(this) }
    }

    companion object {
        private const val MAX_ALERT_LENGTH = 255
        private const val MAX_COMMAND_NAME = 32
        private const val USAGE_COLUMNS = 80
        private val commandLog = Logger.getLogger(VirtualMachine::class.java.name)
        private val loadLog = Logger.getLogger("${VirtualMachine::class.java.name}.load")

        inline fun <reified C : VMComponent> VirtualMachine.with(comp: C) = apply {
            addComponent(comp)
        }

        inline fun <reified C : VMComponent> VirtualMachine.has(): Boolean = hasComponent(C::class)
        inline fun <reified C : VMComponent> VirtualMachine.component(): C {
            return components[C::class] as C
        }

        inline fun <reified C: VMComponent> VirtualMachine.remove() {
            removeComponent(C::class)
        }

        fun create(uuid: UUID = UUID.randomUUID()): VirtualMachine {
            val vm = VirtualMachine(uuid)
            vm.init()
            return vm
        }

        val NULL_MACHINE = unsafeCreate()

        @Deprecated(level = DeprecationLevel.WARNING, message = "This should only be use for unit tests.")
        fun unsafeCreate(): VirtualMachine {
            return VirtualMachine()
        }
    }

    override fun putComponent(component: VMComponent): ComponentManager<VMComponent> {
        _components[component::class] = component
        return this
    }

    override fun addSingletonComponent(
        kclass: KClass<out VMComponent>,
        component: VMComponent
    ): ComponentManager<VMComponent> {
        _components[kclass] = component
        return this
    }
}