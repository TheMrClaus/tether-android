package com.tether.app.protocol

import com.tether.app.protocol.i18n.I18n

/*
 * The fixed English sentences and status words the server sends, in the reader's language (the web's
 * lib/i18n/server-sent.ts). The protocol stays English: a text that matches a listed one exactly is
 * looked up in the pt-BR table, anything else passes through, and English is always unchanged.
 * Call these only where the text is drawn; state and comparisons keep what arrived.
 * The lists are the web's `server.sent.*` rows; ServerSentenceTest holds them to a copy of those.
 */

/** A listed server text: the guards and ptbr.py count its literal as a table key, like a `tr` template. */
private fun serverSent(en: String): String = en

/** The same for a status word: its key carries [STATUS_CTX] ("Ready" also words a session's state). */
private fun serverStatus(en: String): String = en

private const val STATUS_CTX = "server-status"

internal val SERVER_SENTENCES: Set<String> = setOf(
    serverSent("Tether cannot make a token on this machine: it needs the util-linux script tool. You can run claude setup-token in a terminal and paste the token here instead."),
    serverSent("Could not start the Claude CLI. You can run claude setup-token in a terminal and paste the token here instead."),
    serverSent("Tether could not read the sign-in link from claude setup-token. You can run claude setup-token in a terminal and paste the token here instead."),
    serverSent("claude setup-token ended before it gave a token. Start again, or you can run claude setup-token in a terminal and paste the token here instead."),
    serverSent("No token came back for that code. Check the code and start again. You can run claude setup-token in a terminal and paste the token here instead."),
    serverSent("The token setup timed out. Start again. You can run claude setup-token in a terminal and paste the token here instead."),
    serverSent("Claude refused this token. Make a new one, or paste another."),
    serverSent("This token's weekly limit resets at a different time than this account's. Confirm only if it is this account's token."),
    serverSent("Tether could not check which account this token belongs to. Confirm only if it is this account's token."),
    serverSent("The token was not confirmed in time. Start again."),
    serverSent("The token could not be saved. Details are in the server log."),
    serverSent("This account no longer exists."),
    serverSent("Cancelled."),
    serverSent("This token setup was started again or ended elsewhere. Look at its current state and try again."),
    serverSent("That is a token, not the code from the sign-in page. Paste it as a token instead."),
    serverSent("The day the token was made must be a date like 2026-12-26."),
    serverSent("The day the token was made is not a real date."),
    serverSent("The day the token was made cannot be in the future."),
    serverSent("That day is more than 365 days ago: a token made then has ended."),
    serverSent("The token setup id is not valid."),
    serverSent("No token setup is waiting for a code."),
    serverSent("The code is empty."),
    serverSent("That does not look like the code from the sign-in page."),
    serverSent("The code could not be delivered. Start again."),
    serverSent("That is not a one-year Claude token (it starts with sk-ant-oat)."),
    serverSent("No token is waiting for a confirmation."),
    serverSent("The one-year token could not be removed. Details are in the server log."),
    serverSent("No such Claude account."),
    serverSent("Bad request."),
    serverSent("Unknown Claude account endpoint."),
    serverSent("That session no longer exists."),
    serverSent("A message needs text or an attachment."),
    serverSent("A turn is already in progress for this session."),
    serverSent("The concurrent-turn limit has been reached. Try again shortly."),
    serverSent("Another turn is already writing to this native session."),
    serverSent("This session is being recycled. Try again shortly."),
    serverSent("This session is still opening. Try again shortly."),
    serverSent("This session was archived. Your message was not sent."),
    serverSent("This session's previous agent process is still shutting down. Try again shortly."),
    serverSent("This session's previous agent process is still being stopped. Try again shortly."),
    serverSent("Messages are still waiting for this session; delivering them first. Send again after they have gone."),
    serverSent("This fork is still being prepared. Try again in a moment."),
    serverSent("This account is logged out. Log in again from Settings → Accounts to continue."),
    serverSent("This account is logged out and its one-year token was refused. Log in again, or add a new token, in Settings → Accounts."),
    serverSent("A command is already running for this session."),
    serverSent("Could not queue the message."),
    serverSent("That approval answer was not taken. The approval may already be resolved or expired; if its card is still shown, you can answer it again."),
    serverSent("That question is no longer waiting for an answer — it may already have been resolved or has expired."),
    serverSent("That rate-limit prompt is no longer active."),
    serverSent("This session's worktree setup is still running."),
    serverSent("Interrupt the in-progress turn before archiving this session."),
    serverSent("Answer or dismiss the waiting extension prompt before archiving this session."),
    serverSent("Interrupt the in-progress turn before handing off this session."),
    serverSent("This session has already been handed off."),
    serverSent("Answer or dismiss the waiting extension prompt before handing off this session."),
    serverSent("This session's worktree teardown or removal is still running; try again when it has finished."),
    serverSent("That folder is inside an isolated checkout that is being removed; try again when it has finished."),
    serverSent("Could not change fast mode."),
    serverSent("Could not background the command."),
    serverSent("Could not stop the command."),
    serverSent("Invalid request."),
    serverSent("That path is outside the configured allowed roots."),
    serverSent("An item with that name already exists here."),
    serverSent("That folder is not available."),
    serverSent("That file is not available."),
    serverSent("Uploads are limited to 512 MB."),
    serverSent("An account nickname is required."),
    serverSent("Account name must be 1–80 characters."),
    serverSent("That isn't the current password. Nothing was changed."),
    serverSent("The setting could not be saved to the state directory. Nothing was changed."),
    // W127 E3: approval cards (choice labels, descriptions, the adapters' request names)
    serverSent("Allow once"),
    serverSent("Allow for session"),
    serverSent("Always allow"),
    serverSent("Deny"),
    serverSent("Cancel"),
    serverSent("Reject"),
    serverSent("Allow command rule"),
    serverSent("Allow host for session"),
    serverSent("Deny host for session"),
    serverSent("Grant for turn"),
    serverSent("Grant for session"),
    serverSent("Run this command once."),
    serverSent("Allow matching commands for this Codex session."),
    serverSent("Deny this command and continue."),
    serverSent("Cancel this command request."),
    serverSent("Apply the exact command rule proposed by Codex."),
    serverSent("Apply the exact network rule proposed by Codex."),
    serverSent("Apply this file change once."),
    serverSent("Allow matching file changes for this Codex session."),
    serverSent("Deny this file change and continue."),
    serverSent("Cancel this file-change request."),
    serverSent("Run this tool call once."),
    serverSent("Allow this tool for the rest of this Codex session."),
    serverSent("Allow this tool from now on; Codex remembers it in its own config."),
    serverSent("Deny this tool call and continue."),
    serverSent("Cancel this tool call."),
    serverSent("Grant the selected requested permissions for this turn."),
    serverSent("Grant the selected requested permissions for this session."),
    serverSent("Grant no additional permissions."),
    serverSent("Run this request once."),
    serverSent("Reject this request. OpenCode also rejects every other pending request in this session."),
    serverSent("Remember this choice"),
    serverSent("Command"),
    serverSent("File change"),
    serverSent("Network access"),
    serverSent("Additional permissions"),
    serverSent("Extension prompt"),
)

/** Server texts the web words with keys of its own, so they are not among its `server.sent.*` rows. */
internal val APP_SERVER_SENTENCES: Set<String> = setOf(
    serverSent("Skipping tool approvals needs an owner sign-in."),
    serverSent("Your proxy isn't sending the visitor's address, so limits are shared."),
    serverSent("How do visitors reach Tether?"),
    serverSent("Visitors seem to reach Tether through Cloudflare. Is that right?"),
    serverSent("Visitors seem to reach Tether directly. Is that right?"),
)

internal val SERVER_STATUS_WORDS: Set<String> = setOf(
    serverStatus("Needs authentication"),
    serverStatus("Ready"),
    serverStatus("Limit reached"),
    serverStatus("Available"),
)

/** A server's refusal or message as the screen shows it. */
fun serverSentence(text: String): String =
    if (text in SERVER_SENTENCES || text in APP_SERVER_SENTENCES) I18n.text(text, null) else text

/** A status word of an engine control snapshot as the screen shows it. */
fun serverStatusWord(word: String): String = if (word in SERVER_STATUS_WORDS) I18n.text(word, STATUS_CTX) else word

/** The names a tool row can carry that are Tether's own words, not a tool's name (approval and prompt rows). */
private val SERVER_TOOL_LABELS: Set<String> = setOf(
    serverSent("Command"),
    serverSent("File change"),
    serverSent("Network access"),
    serverSent("Additional permissions"),
    serverSent("Extension prompt"),
)

/** A tool name as a row shows it: the server's own labels in the reader's language, any real tool name as it is. */
fun serverToolLabel(name: String): String = if (name in SERVER_TOOL_LABELS) serverSentence(name) else name

private val HOST_ACCOUNT_NAMES: Set<String> = setOf(serverSent("Claude Code (default)"), serverSent("Host default"))

/**
 * The two names Tether itself gives the host's own login (the web's lib/i18n/account-label.ts). They stay English
 * in state; call this only where the name is drawn. Any other name (a nickname) passes through.
 */
fun accountLabelText(label: String): String = if (label in HOST_ACCOUNT_NAMES) I18n.text(label, null) else label

private val HOST_USAGE_WORDS: Set<String> = setOf(
    serverSent("OS-visible (host)"),
    serverSent("OS-visible (container)"),
    serverSent("Tokens today"),
    serverSent("Reported tokens today"),
)

/** The server's fixed scope and token labels on the Host & usage tile (the web's overview-host.tsx :82, :118). */
fun hostUsageWords(text: String): String = if (text in HOST_USAGE_WORDS) I18n.text(text, null) else text
