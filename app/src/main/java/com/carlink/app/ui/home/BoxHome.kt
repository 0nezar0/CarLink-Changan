package com.carlink.app.ui.home

import androidx.compose.runtime.Composable

// TODO(Phase 5): restore AI Box home integration when autokit and AiBoxAndroidMode are ported.
internal fun HomeUi.withBox(): HomeUi = this

internal fun boxSession(ui: HomeUi): Boolean = false

internal fun boxReady(mode: HomeMode, ui: HomeUi): Boolean = false

@Composable
internal fun boxStepNames(): List<String> = emptyList()

@Composable
internal fun boxCopy(mode: HomeMode, ui: HomeUi, elapsed: String): Pair<String, String>? = null

@Composable
internal fun boxStatusItem(
    mode: HomeMode,
    ui: HomeUi,
    onConnect: () -> Unit,
    onOpen: () -> Unit,
): StatusItem? = null
