package org.lamina.android.core.themeengine

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ThemeEngineHiltModule {

    @Binds
    @Singleton
    abstract fun bindThemeApplicationStore(
        impl: DataStoreThemeApplicationStore,
    ): ThemeApplicationStore

    @Binds
    @Singleton
    abstract fun bindThemeCatalogGateway(
        impl: RepositoryThemeCatalogGateway,
    ): ThemeCatalogGateway

    @Binds
    @Singleton
    abstract fun bindLauncherWorkspaceGateway(
        impl: RepositoryLauncherWorkspaceGateway,
    ): LauncherWorkspaceGateway

    @Binds
    @Singleton
    abstract fun bindWallpaperPlatformGateway(
        impl: AndroidWallpaperEngine,
    ): WallpaperPlatformGateway
}
