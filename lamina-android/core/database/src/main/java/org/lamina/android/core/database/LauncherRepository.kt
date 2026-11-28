package org.lamina.android.core.database

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.lamina.android.core.model.LauncherWorkspaceState
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists launcher pages, dock items, folders, icon mappings, favorites, and launcher-local
 * recency timestamps in Room cleanly separated from theme package importing.
 */
@Singleton
class LauncherRepository @Inject constructor(
    private val launcherDao: LauncherDao,
    private val transactionRunner: DatabaseTransactionRunner,
) {
    val workspaceFlow: Flow<LauncherWorkspaceState> =
        launcherDao.observeWorkspace().map { entity ->
            entity?.toDomain() ?: LauncherWorkspaceState()
        }

    suspend fun getWorkspace(): LauncherWorkspaceState =
        launcherDao.getWorkspace()?.toDomain() ?: LauncherWorkspaceState()

    suspend fun saveWorkspace(workspace: LauncherWorkspaceState) {
        transactionRunner.runInTransaction {
            launcherDao.upsertWorkspace(workspace.toEntity(System.currentTimeMillis()))
        }
    }

    suspend fun mutateWorkspace(transform: (LauncherWorkspaceState) -> LauncherWorkspaceState): LauncherWorkspaceState {
        return transactionRunner.runInTransaction {
            val current = launcherDao.getWorkspace()?.toDomain() ?: LauncherWorkspaceState()
            val updated = transform(current)
            if (updated != current) {
                launcherDao.upsertWorkspace(updated.toEntity(System.currentTimeMillis()))
            }
            updated
        }
    }
}
