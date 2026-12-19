package com.tether.app.protocol

/** v193 (W122 DMN-4): one program's identity, the pair the server checks before it stops anything (lib/protocol-schema-lv.ts `expect`). */
data class StopProgramId(val pid: Long, val startTime: String)

/**
 * v193: one program a session started (`stop_session_programs_result.programs` / `.stillRunning`). [startedAt] is epoch ms when the
 * server knows it; [failReason] ("refused" | "timeout" | "other") only on a still-running row.
 */
data class StopProgram(
    val pid: Long,
    val startTime: String,
    val startedAt: Long? = null,
    val command: String,
    val failReason: String? = null,
) {
    val id: StopProgramId get() = StopProgramId(pid, startTime)
}
