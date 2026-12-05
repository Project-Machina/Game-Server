package com.server.engine.game

import com.server.engine.game.components.ComponentFactory
import com.server.engine.game.entity.vms.VMComponent
import com.server.engine.game.entity.vms.accounts.SystemAccountComponent
import com.server.engine.game.entity.vms.components.NetworkCardComponent
import com.server.engine.game.entity.vms.components.hdd.HardDriveComponent
import com.server.engine.game.entity.vms.components.hdd.StorageRackComponent
import com.server.engine.game.entity.vms.components.motherboard.MotherboardComponent
import com.server.engine.game.entity.vms.components.pages.HomePageComponent
import com.server.engine.game.entity.vms.components.power.PowerStorageComponent
import com.server.engine.game.entity.vms.components.vevents.SystemLogsComponent
import com.server.engine.game.entity.vms.processes.ProcessComponent
import com.server.engine.game.entity.vms.processes.VirtualProcessComponent
import com.server.engine.game.entity.vms.processes.components.OnFinishProcessComponent
import com.server.engine.game.entity.vms.processes.components.ResourceComponent
import com.server.engine.game.entity.vms.processes.components.ResourceUsageComponent
import com.server.engine.game.entity.vms.processes.components.exploitation.BruteforceComponent
import com.server.engine.game.entity.vms.processes.components.logs.ClearLogsComponent
import com.server.engine.game.entity.vms.processes.components.logs.HideLogComponent
import com.server.engine.game.entity.vms.processes.components.software.*
import com.server.engine.game.entity.vms.software.SoftwareComponent
import com.server.engine.game.entity.vms.software.component.ProcessOwnerComponent
import com.server.engine.game.entity.vms.software.component.TextComponent
import com.server.engine.game.entity.vms.software.component.VersionedComponent
import com.server.engine.game.entity.vms.software.component.VisibleComponent
import com.server.engine.game.world.GameWorld
import com.server.engine.game.world.InternetProtocolManager
import com.server.engine.game.world.OnlinePlayers
import com.server.engine.game.world.tick.NpcTick
import com.server.engine.game.world.tick.PlayerTick
import com.server.engine.game.world.tick.VirtualMachineTick
import com.server.engine.game.world.tick.events.WorldTickSubscription
import com.server.engine.network.channel.login.NetworkLoginHandler
import com.server.engine.packets.login.LoginAuthenticator
import com.server.engine.packets.login.LoginHandler
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module

val etcModule = module {
    single { InternetProtocolManager() }
    single { VirtualMachineTick() }
    single { PlayerTick() }
    single { NpcTick() }
    single { WorldTickSubscription() }
    single { GameWorld() }
    single { OnlinePlayers() }
    single { LoginAuthenticator() }
    single { LoginHandler() } bind NetworkLoginHandler::class
}

val softCompsModule = module {
    single<ComponentFactory<out SoftwareComponent>>(named(TextComponent::class.simpleName!!)) { TextComponent }
    single<ComponentFactory<out SoftwareComponent>>(named(VersionedComponent::class.simpleName!!)) { VersionedComponent }
    single<ComponentFactory<out SoftwareComponent>>(named(ProcessOwnerComponent::class.simpleName!!)) { ProcessOwnerComponent }
    single<ComponentFactory<out SoftwareComponent>>(named(VisibleComponent::class.simpleName!!)) { VisibleComponent }
}

val processCompsModule = module {
    single<ComponentFactory<out OnFinishProcessComponent>>(named(DownloadSoftwareComponent::class.simpleName!!)) { DownloadSoftwareComponent }
    single<ComponentFactory<out OnFinishProcessComponent>>(named(UploadSoftwareComponent::class.simpleName!!)) { UploadSoftwareComponent }
    single<ComponentFactory<out OnFinishProcessComponent>>(named(InstallSoftwareComponent::class.simpleName!!)) { InstallSoftwareComponent }
    single<ComponentFactory<out OnFinishProcessComponent>>(named(HideSoftwareComponent::class.simpleName!!)) { HideSoftwareComponent }
    single<ComponentFactory<out OnFinishProcessComponent>>(named(SeekSoftwareComponent::class.simpleName!!)) { SeekSoftwareComponent }
    single<ComponentFactory<out OnFinishProcessComponent>>(named(ClearLogsComponent::class.simpleName!!)) { ClearLogsComponent }
    single<ComponentFactory<out OnFinishProcessComponent>>(named(BruteforceComponent::class.simpleName!!)) { BruteforceComponent }
    single<ComponentFactory<out OnFinishProcessComponent>>(named(HideLogComponent::class.simpleName!!)) { HideLogComponent }
    single<ComponentFactory<out ResourceComponent>>(named(ResourceUsageComponent::class.simpleName!!)) { ResourceUsageComponent }
    single<ComponentFactory<out ProcessComponent>>(named(SoftwareLinkComponent::class.simpleName!!)) { SoftwareLinkComponent }
}

val vmCompsModule = module {
    single<ComponentFactory<out VMComponent>>(named(NetworkCardComponent::class.simpleName!!)) { NetworkCardComponent }
    single<ComponentFactory<out VMComponent>>(named(HardDriveComponent::class.simpleName!!)) { HardDriveComponent }
    single<ComponentFactory<out VMComponent>>(named(PowerStorageComponent::class.simpleName!!)) { PowerStorageComponent }
    single<ComponentFactory<out VMComponent>>(named(MotherboardComponent::class.simpleName!!)) { MotherboardComponent }
    single<ComponentFactory<out VMComponent>>(named(StorageRackComponent::class.simpleName!!)) { StorageRackComponent }
    single<ComponentFactory<out VMComponent>>(named(SystemAccountComponent::class.simpleName!!)) { SystemAccountComponent }
    single<ComponentFactory<out VMComponent>>(named(SystemLogsComponent::class.simpleName!!)) { SystemLogsComponent }
    single<ComponentFactory<out VMComponent>>(named(VirtualProcessComponent::class.simpleName!!)) { VirtualProcessComponent }
    single<ComponentFactory<out VMComponent>>(named(HomePageComponent::class.simpleName!!)) { HomePageComponent }
}