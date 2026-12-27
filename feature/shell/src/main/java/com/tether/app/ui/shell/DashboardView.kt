package com.tether.app.ui.shell

import com.tether.app.protocol.i18n.tr
import com.tether.app.protocol.office.officeTopBarHref
import com.tether.app.protocol.office.officeSupported
import com.tether.app.protocol.office.officeTopBarIdle
import com.tether.app.protocol.office.rememberedViewKey

/** Owner, 2026-12-26: "remove the office from tether, leave the code." (lib/dashboard-view.ts `OFFICE_ENABLED`); set true to bring it back. */
private const val OFFICE_ENABLED = false

/** What every door to the Office reads. Only the Office's own tests turn it on. */
internal object OfficeSwitch {
    var enabled: Boolean = OFFICE_ENABLED

    /** The Office can be opened: switched on, and the server speaks protocol 174 or later. */
    fun shown(serverProtocol: Int?): Boolean = enabled && officeSupported(serverProtocol)
}

/**
 * T15.4: the console's top-level views (lib/dashboard-view.mjs `DASHBOARD_VIEWS`,
 * OVERVIEW_STUDIO_PLAN.md §4). [key] is the web's `?view=` value and what is remembered.
 */
enum class DashboardView(val key: String) {
    Overview("overview"),
    Sessions("sessions"),
    Scheduled("scheduled"),
    /** L8b: the Office (lib/dashboard-view.ts:18-20 `DASHBOARD_VIEWS` includes "office"); shown only against a server at protocol 174 or later. */
    Office("office"),
    ;

    companion object {
        /** `normalizeView`: a known, switched-on view id, else null (a stored or saved "office" falls through while the Office is off). */
        fun of(key: String?): DashboardView? = entries.firstOrNull { it.key == key && (it != Office || OfficeSwitch.enabled) }
    }
}

/**
 * The top bar's destinations (components/topbar.tsx `DESTINATIONS`, in order): the three views
 * and Usage, which on the web is a page of its own (`/usage`), never a remembered view.
 */
enum class TopBarDestination(val view: DashboardView?) {
    Overview(DashboardView.Overview),
    Sessions(DashboardView.Sessions),
    Scheduled(DashboardView.Scheduled),
    Usage(null),
    /** topbar.tsx:59-66: Office is last in the phone menu and after Accounts on the wide bar (a [BarItem] of its own). */
    Office(DashboardView.Office),
    ;

    val label: String
        get() = when (this) {
            Overview -> tr("Overview")
            Sessions -> tr("Sessions")
            Scheduled -> tr("Scheduled")
            Usage -> tr("Usage")
            Office -> tr("Office")
        }

    companion object {
        fun of(view: DashboardView): TopBarDestination = entries.first { it.view == view }
    }
}

/** Why a view was chosen at boot (`resolveDashboardView`'s `source`). */
enum class ViewSource { SessionLink, Stored, ExistingInstall, FreshInstall }

/**
 * lib/dashboard-view.mjs `resolveDashboardView` for the app: a session opened by a link (a
 * notification, a deep link, a session link) always wins and shows Sessions; else the remembered
 * last view; else an install that already kept preferences before that record existed keeps
 * last-session restoration (Sessions); a fresh install starts on the Overview. The app has no URL,
 * so the web's `?view=` step has no counterpart; a link carries a session or nothing.
 */
object DashboardViews {
    fun resolve(sessionLink: Boolean, storedView: String?, hasExistingPreferences: Boolean, serverProtocol: Int? = null): Pair<DashboardView, ViewSource> = when {
        sessionLink -> DashboardView.Sessions to ViewSource.SessionLink
        // L8b (judge #4): an older server's web has no "office" view, so a stored "office" falls through exactly like an unknown key until the protocol is known and >= 174.
        DashboardView.of(rememberedViewKey(storedView, serverProtocol, null)) != null -> DashboardView.of(storedView)!! to ViewSource.Stored
        hasExistingPreferences -> DashboardView.Sessions to ViewSource.ExistingInstall
        else -> DashboardView.Overview to ViewSource.FreshInstall
    }
}

/**
 * The views behind the one on screen, oldest first: Android Back plays the web's browser Back
 * between major views (dashboard.tsx `pushView`). A navigation to a different view pushes the
 * current one; one to the view already showing is a no-op (`if (readView() === next) return`), so
 * session-to-session selection never grows it (the web's replace-history behaviour). Back pops;
 * empty, Back leaves the app. Bounded so a long day of switching cannot grow the saved state.
 *
 * ta-coik.43: a Sessions entry also names its conversation, as the web's URL carries `?session=`
 * (dashboard.tsx 90fbb9f :110 `pushView("sessions", id)`, kept current by the `replaceState` at
 * :1080-1096 while Sessions shows): [session] is the current entry's, [behindSessions] those behind
 * (index for index with [behind]). Back onto an entry that names one re-selects it (:1110-1118).
 */
data class ViewHistory(
    val current: DashboardView?,
    val behind: List<DashboardView> = emptyList(),
    val behindSessions: List<String?> = List(behind.size) { null },
    val session: String? = null,
    /** L8b: an Office entry's route, the web's query string (`?view=office&harness=...`), carried per entry like [session]; null on every other entry. */
    val office: String? = null,
    val behindOffice: List<String?> = List(behind.size) { null },
) {
    /**
     * Show [next]; the view it replaces goes behind it, with the conversation it named. Null
     * [current] (boot) pushes nothing. [sessionId] is the new Sessions entry's conversation.
     */
    fun navigate(next: DashboardView, sessionId: String? = null): ViewHistory = when (current) {
        next -> this
        null -> copy(current = next, session = sessionId.takeIf { next == DashboardView.Sessions }, office = OFFICE_WHOLE.takeIf { next == DashboardView.Office })
        else -> push(next, sessionId.takeIf { next == DashboardView.Sessions }, OFFICE_WHOLE.takeIf { next == DashboardView.Office })
    }

    private fun push(next: DashboardView, sessionId: String?, officeSearch: String?) = ViewHistory(
        next,
        (behind + current!!).takeLast(MAX_BEHIND),
        (behindSessions + session).takeLast(MAX_BEHIND),
        sessionId,
        officeSearch,
        (behindOffice + office).takeLast(MAX_BEHIND),
    )

    /**
     * The top bar's Office (office-view.ts:577-594 `officeTopBarHref`/`officeTopBarIdle`): from another view it opens the whole office as one new entry;
     * from the Office it opens the whole office as a new entry too, unless it is already showing it (a no-op, no entry).
     */
    fun openOfficeFromBar(): ViewHistory {
        if (current != DashboardView.Office) return navigate(DashboardView.Office)
        val search = office ?: OFFICE_WHOLE
        if (officeTopBarIdle(search, true)) return this
        return push(DashboardView.Office, null, officeTopBarHref(search, "/").substringAfter('?'))
    }

    /** A zoom step, `markOfficeWorkspace`: REPLACES the Office entry on screen (dashboard.tsx:212-252, no history entry). */
    fun officeReplace(search: String): ViewHistory = if (current != DashboardView.Office || office == search) this else copy(office = search)

    /** A push inside the office (the back pill, plate tap's second half, Workspaces' second half): one new Office entry. */
    fun officePush(search: String): ViewHistory = if (current != DashboardView.Office) this else push(DashboardView.Office, null, search)

    /** dashboard.tsx 90fbb9f :1080-1096 (`replaceState`): the Sessions entry on screen names [sessionId]. */
    fun withSession(sessionId: String?): ViewHistory =
        if (current != DashboardView.Sessions || session == sessionId) this else copy(session = sessionId)

    val canGoBack: Boolean get() = behind.isNotEmpty()

    fun back(): ViewHistory =
        if (behind.isEmpty()) this else ViewHistory(
            behind.last(), behind.dropLast(1), behindSessions.dropLast(1), behindSessions.last(), behindOffice.last(), behindOffice.dropLast(1),
        )

    /** One string for the saved-instance state (`rememberSaveable`). */
    fun encode(): String =
        (listOf(entry(current, session, office)) + behind.indices.map { entry(behind[it], behindSessions[it], behindOffice[it]) }).joinToString(",")

    companion object {
        const val MAX_BEHIND = 32

        /** The whole office with nothing set: `view=office`. */
        const val OFFICE_WHOLE = "view=office"

        private fun entry(view: DashboardView?, session: String?, office: String?): String =
            view?.key.orEmpty() + ((if (view == DashboardView.Office) office else session)?.let { "=" + java.net.URLEncoder.encode(it, "UTF-8") }.orEmpty())

        private fun parse(part: String): Pair<DashboardView?, String?> {
            val at = part.indexOf('=')
            if (at < 0) return DashboardView.of(part) to null
            return DashboardView.of(part.substring(0, at)) to java.net.URLDecoder.decode(part.substring(at + 1), "UTF-8")
        }

        fun decode(saved: String): ViewHistory {
            val parts = saved.split(',').map(::parse)
            val (view, session) = parts.first()
            val behind = parts.drop(1).filter { it.first != null }
            val isOffice = view == DashboardView.Office
            return ViewHistory(
                view, behind.map { it.first!! }, behind.map { if (it.first == DashboardView.Office) null else it.second }, session.takeUnless { isOffice },
                session.takeIf { isOffice }, behind.map { if (it.first == DashboardView.Office) it.second else null },
            )
        }
    }
}
