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

internal fun library(view: SetupView): SetupLibrary =
    SetupLibrary(false, 0, emptyList(), null, emptyList(), emptyList(), emptyList(), emptyList(), false)
