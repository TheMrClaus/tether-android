package com.tether.app.ui.settings

import com.tether.app.client.SetupOffer
import com.tether.app.client.SetupRule
import com.tether.app.client.SetupView

// What the list page shows, in order (the web's LibraryView, components/shared-setup-views.tsx).

/** [all]: every account has the copy, so accounts added later get the rule too. */
internal data class SetupOfferCard(val offer: SetupOffer, val all: Boolean)

/** [end] null: the row says nothing about who has it. */
internal data class SetupRuleRow(val rule: SetupRule, val end: SetupWhoEnd?)

internal data class SetupHandRow(val group: SetupHandGroup, val end: SetupWhoEnd)

internal data class SetupLibrary(
    val single: Boolean,
    val total: Int,
    val offers: List<SetupOfferCard>,
    val instructionsEnd: SetupWhoEnd?,
    val shared: List<SetupRuleRow>,
    val notShared: List<SetupRuleRow>,
    val hand: List<SetupHandRow>,
    val unused: List<SetupRuleRow>,
    val empty: Boolean,
)

internal fun library(view: SetupView): SetupLibrary {
    val total = writable(view.accounts).size
    val single = total < 2
    val byId = view.accounts.associateBy { it.id }
    fun rows(group: SetupGroup) = rulesIn(view, group).map { rule ->
        val end = whoEnd(rule.who, view.accounts, rule.targets)
        SetupRuleRow(rule, end.takeUnless { group == SetupGroup.Unused || (single && !it.asks) })
    }
    val unreadable = view.instructions.accounts.count { it.line == "unreadable" && view.instructions.who.includes(it.accountId) }
    val instructionsEnd = if (unreadable > 0) SetupWhoEnd.Problem(unreadable) else whoEnd(view.instructions.who, view.accounts)
    val hand = handGroups(view).map { group ->
        val only = byId[group.accountIds.first()]
        val end = if (group.accountIds.size == 1 && only != null) SetupWhoEnd.Only(only) else SetupWhoEnd.Some(group.accountIds.size, total, andNew = false)
        SetupHandRow(group, end)
    }
    val offers = view.offers.take(3).map { offer -> SetupOfferCard(offer, writable(view.accounts).all { it.id in offer.accountIds }) }
    val shared = rows(SetupGroup.Shared)
    val notShared = rows(SetupGroup.NotShared)
    return SetupLibrary(
        single = single,
        total = total,
        offers = offers,
        instructionsEnd = instructionsEnd.takeUnless { single },
        // One account: no groups, its rules follow the instructions.
        shared = if (single) shared + notShared else shared,
        notShared = if (single) emptyList() else notShared,
        hand = hand,
        unused = rows(SetupGroup.Unused),
        empty = view.rules.isEmpty() && view.offers.isEmpty() && hand.isEmpty(),
    )
}
