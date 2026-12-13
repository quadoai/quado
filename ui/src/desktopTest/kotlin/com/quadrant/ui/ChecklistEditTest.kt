package com.quadrant.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The note body's hidden "[ ] " markers (2026-12-06 bug hunt: the monkey test crash and a lost marker). */
class ChecklistEditTest {
    @Test fun aCompositionInsideAHiddenMarkerIsDropped() {
        val text = "list\n[ ] "
        // Gboard composing over "] " at the very end drew as nothing and crashed the cursor report.
        val v = ChecklistEdit.settle(TextFieldValue(text, TextRange(text.length), composition = TextRange(text.length - 2, text.length)))
        assertNull(v.composition)
        // A whole word after the marker keeps its composition.
        val w = "[ ] milk"
        assertEquals(TextRange(4, 8), ChecklistEdit.settle(TextFieldValue(w, TextRange(8), composition = TextRange(4, 8))).composition)
    }

    @Test fun aCaretInsideAMarkerMovesAfterIt() {
        assertEquals(TextRange(4), ChecklistEdit.settle(TextFieldValue("[ ] milk", TextRange(2))).selection)
        assertEquals(TextRange(0), ChecklistEdit.settle(TextFieldValue("[ ] milk", TextRange(0))).selection)
    }

    @Test fun everyMappedOffsetStaysInsideTheDrawnText() {
        val text = "Groceries\n[ ] milk\n[x] eggs\n- bread\n[ ] "
        val t = ChecklistTransformation.Plain.filter(AnnotatedString(text))
        for (o in 0..text.length) assert(t.offsetMapping.originalToTransformed(o) in 0..t.text.length) { "offset $o" }
        for (o in 0..t.text.length) assert(t.offsetMapping.transformedToOriginal(o) in 0..text.length) { "drawn $o" }
    }

    @Test fun backspaceOnAnEmptyLineAboveAnItemKeepsTheItem() {
        val old = TextFieldValue("Groceries\n\n[ ] milk", TextRange(11))
        val new = TextFieldValue("Groceries\n[ ] milk", TextRange(10))
        assertEquals("Groceries\n[ ] milk", ChecklistEdit.repair(old, new).text)
    }
}
