package org.lamina.android.core.rootruntime

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RootRuntimeModule {

    @Binds
    @Singleton
    abstract fun bindRootShellTransport(impl: AndroidRootShellTransport): RootShellTransport

    @Binds
    @Singleton
    abstract fun bindRootStorageStatsProvider(impl: AndroidRootStorageStatsProvider): RootStorageStatsProvider

    @Binds
    @Singleton
    abstract fun bindOverlayToolingProbe(impl: AndroidOverlayToolingProbe): OverlayToolingProbe

    @Binds
    @Singleton
    abstract fun bindTrustedRootSourceRegistry(impl: DefaultTrustedRootSourceRegistry): TrustedRootSourceRegistry

    @Binds
    @Singleton
    abstract fun bindRootAuditAndBackupGateway(impl: RootAuditAndBackupStore): RootAuditAndBackupGateway

    @Binds
    @Singleton
    abstract fun bindOverlayCompilerBridge(impl: AndroidOverlayCompilerBridge): OverlayCompilerBridge

    @Binds
    @Singleton
    abstract fun bindOverlaySigningConfigProvider(impl: FileOverlaySigningConfigProvider): OverlaySigningConfigProvider

    @Binds
    @Singleton
    abstract fun bindOverlayCompilerProcessRunner(impl: DefaultOverlayCompilerProcessRunner): OverlayCompilerProcessRunner

    @Binds
    @Singleton
    abstract fun bindTargetPackageMetadataProvider(impl: AndroidTargetPackageMetadataProvider): TargetPackageMetadataProvider
}
