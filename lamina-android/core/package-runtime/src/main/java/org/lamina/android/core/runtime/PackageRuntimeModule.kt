package org.lamina.android.core.runtime

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PackageRuntimeModule {

    @Binds
    @Singleton
    abstract fun bindPackageStorageGateway(
        impl: AndroidThemePackageImporter,
    ): PackageStorageGateway
}
