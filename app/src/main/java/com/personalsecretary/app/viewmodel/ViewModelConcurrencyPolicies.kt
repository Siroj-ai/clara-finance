package com.personalsecretary.app.viewmodel

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun <T> loadOnIoThenApply(
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    load: suspend () -> T,
    applyOnCaller: suspend (T) -> Unit
) {
    val value = withContext(ioDispatcher) { load() }
    applyOnCaller(value)
}

internal suspend fun <T> runWithBusyFlag(
    setBusy: (Boolean) -> Unit,
    block: suspend () -> T
): T {
    setBusy(true)
    try {
        return block()
    } finally {
        setBusy(false)
    }
}

internal suspend fun shutdownViewModelResources(
    unloadGemma: suspend () -> Unit,
    closeDatabase: () -> Unit
) {
    try {
        unloadGemma()
    } finally {
        closeDatabase()
    }
}
