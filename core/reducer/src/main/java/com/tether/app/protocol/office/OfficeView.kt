package com.tether.app.protocol.office

import kotlinx.serialization.Serializable

// Port of lib/office-view.ts (andpar-ref 83ac0ea5). L8a ports only the shared label type so far; the rest of the view-model is open (receipt).

/** A placed pill label (office-view.ts:1093): room px at scale 1; [free] is false when no candidate spot was free (D74 e). */
@Serializable
data class PlacedLabel(val charId: String, val x: Double, val y: Double, val w: Double, val h: Double, val spot: String, val free: Boolean)
