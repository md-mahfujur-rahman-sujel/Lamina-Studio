package org.lamina.android.core.compatibility

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class CompatibilityModule {
    @Binds
    @Singleton
    abstract fun bindDeviceInfoProvider(impl: AndroidDeviceInspector): DeviceInfoProvider

    @Binds
    @Singleton
    abstract fun bindExpandedDeviceInfoProvider(impl: AndroidDeviceInspector): ExpandedDeviceInfoProvider

    @Binds
    @Singleton
    abstract fun bindFirmwareCompatibilityStore(impl: FileFirmwareCompatibilityDatabase): FirmwareCompatibilityStore
}
