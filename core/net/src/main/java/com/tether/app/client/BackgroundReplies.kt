package com.tether.app.client

import com.tether.app.protocol.helpers.RestartEngineUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** `stop_background_result` as the web stores it (use-tether.ts:1729-1735): [n] counts the replies of one row, so a repeat is seen as new. */
data class BackgroundStopReply(val status: String, val error: String?, val n: Int)

/** Per-socket reply map (key `"$sessionId|$rowKey"`); [epoch] goes up on every hello and the map starts empty (a reply cannot arrive on a new socket). */
data class BackgroundStopReplies(val epoch: Int = 0, val byKey: Map<String, BackgroundStopReply> = emptyMap())

/** `restart_engine_result` as the web stores it (use-tether.ts:1736-1744): the reply fields plus [n]. */
data class RestartReply(val reply: RestartEngineUi.Reply, val n: Int)

data class RestartReplies(val epoch: Int = 0, val bySession: Map<String, RestartReply> = emptyMap())

internal val NoBackgroundStopReplies: StateFlow<BackgroundStopReplies> = MutableStateFlow(BackgroundStopReplies())
internal val NoRestartReplies: StateFlow<RestartReplies> = MutableStateFlow(RestartReplies())
