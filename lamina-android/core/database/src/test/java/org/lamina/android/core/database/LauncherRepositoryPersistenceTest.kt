package org.lamina.android.core.database

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.lamina.android.core.model.LauncherPageSpec
import org.lamina.android.core.model.LauncherSlotItem
import org.lamina.android.core.model.LauncherWorkspaceState

class LauncherRepositoryPersistenceTest {

    private class FakeLauncherDao : LauncherDao {
        private val state = MutableStateFlow<LauncherWorkspaceEntity?>(null)
        override fun observeWorkspace(): Flow<LauncherWorkspaceEntity?> = state
        override suspend fun getWorkspace(): LauncherWorkspaceEntity? = state.value
        override suspend fun upsertWorkspace(entity: LauncherWorkspaceEntity) {
            state.value = entity
        }
    }

    private fun directTxRunner() = object : DatabaseTransactionRunner {
        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()
    }

    @Test
    fun `launcher workspace pages, dock, folders, icon mappings, and recents survive simulated process restart`() = runTest {
        val dao = FakeLauncherDao()
        val initialRepo = LauncherRepository(dao, directTxRunner())

        val mailApp = LauncherSlotItem.AppShortcut("dock-mail", "org.example.mail", "org.example.mail.Main", "Mail")
        val folder = LauncherSlotItem.Folder(
            itemId = "folder-1",
            title = "Media",
            apps = listOf(
                LauncherSlotItem.AppShortcut("app-cam", "org.example.cam", "org.example.cam.Main", "Camera"),
                LauncherSlotItem.AppShortcut("app-photos", "org.example.photos", "org.example.photos.Main", "Photos"),
            ),
        )

        initialRepo.mutateWorkspace {
            LauncherWorkspaceState(
                pages = listOf(
                    LauncherPageSpec("page-0", listOf(folder)),
                    LauncherPageSpec("page-1"),
                ),
                dockItems = listOf(mailApp),
                iconMappings = mapOf("org.example.mail/org.example.mail.Main" to "assets/icons/mail.svg"),
                favoriteComponentKeys = listOf("org.example.cam/org.example.cam.Main"),
                recentLaunchEpochs = mapOf("org.example.mail/org.example.mail.Main" to 1_700_000_000L),
                initializedFromDiscovery = true,
            )
        }

        // Simulate app process death and cold restart with a fresh LauncherRepository over persisted DAO row
        val restartedRepo = LauncherRepository(dao, directTxRunner())
        val restored = restartedRepo.getWorkspace()

        assertTrue(restored.initializedFromDiscovery)
        assertEquals(2, restored.pages.size)
        assertEquals(1, restored.dockItems.size)
        assertEquals("org.example.mail", restored.dockItems.first().packageName)

        val restoredFolder = restored.pages[0].items.first() as LauncherSlotItem.Folder
        assertEquals("Media", restoredFolder.title)
        assertEquals(2, restoredFolder.apps.size)
        assertEquals("assets/icons/mail.svg", restored.iconMappings["org.example.mail/org.example.mail.Main"])
        assertEquals(listOf("org.example.cam/org.example.cam.Main"), restored.favoriteComponentKeys)
        assertEquals(1_700_000_000L, restored.recentLaunchEpochs["org.example.mail/org.example.mail.Main"])
    }
}
