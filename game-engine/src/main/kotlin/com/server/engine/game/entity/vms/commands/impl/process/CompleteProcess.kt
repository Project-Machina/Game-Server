package com.server.engine.game.entity.vms.commands.impl.process

import com.server.engine.game.entity.vms.VirtualMachine
import com.server.engine.game.entity.vms.VirtualMachine.Companion.component
import com.server.engine.game.entity.vms.alert
import com.server.engine.game.entity.vms.commands.VmCommand
import com.server.engine.game.entity.vms.processes.VirtualProcess
import com.server.engine.game.entity.vms.processes.VirtualProcessComponent
import com.server.engine.game.entity.vms.vlog
import com.xenomachina.argparser.ArgParser

class CompleteProcess(
    override val args: Array<String>,
    override val parser: ArgParser,
    override val source: VirtualMachine
) : VmCommand {

    override val name: String = "fproc"

    val pid: Int by parser.positional("Process Identification Number (PID)") { toInt() }

    override suspend fun execute(): VirtualProcess {
        val pc = source.component<VirtualProcessComponent>().activeProcesses[pid]
        if(pc == null) {
            source.alert("No process with PID $pid.", "Complete Process")
        } else if(!pc.isIndeterminate && !pc.isComplete) {
            source.alert("${pc.name} has not finished.", "Complete Process")
        } else if(!pc.shouldComplete) {
            pc.shouldComplete = true
            source.vlog("localhost", "Completed Process - ${pc.name}")
        }
        return VirtualProcess.NO_PROCESS
    }
}
