package com.tether.app.protocol.helpers

import com.tether.app.protocol.tree.JsArr
import com.tether.app.protocol.tree.JsObj
import com.tether.app.protocol.tree.JsStr
import com.tether.app.protocol.tree.js
import org.junit.Assert.assertEquals
import org.junit.Test

/** Pins the English of the legacy group's model count. */
class ModelPickerPluralTest {
    private fun description(count: Int): String? {
        val rows = (0 until count).map { JsObj.of("value" to js("m$it"), "legacy" to js(true)) }
        val options = ModelPicker.groupModelOptions(JsArr.of(rows), JsArr.EMPTY) as JsArr
        val group = options.firstOrNull { (it["value"] as? JsStr)?.value == ModelPicker.LEGACY_GROUP_VALUE }
        return (group?.get("description") as? JsStr)?.value
    }

    @Test
    fun legacyGroupDescription() {
        assertEquals(
            listOf(null, "1 older model the CLI still accepts", "2 older models the CLI still accepts", "1500 older models the CLI still accepts"),
            listOf(0, 1, 2, 1500).map(::description),
        )
    }
}
