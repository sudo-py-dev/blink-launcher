package com.blink.launcher.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SlotTargetTest {
    @Test fun contactIdsRoundTrip() {
        val id = SlotTarget.contactId("abc:123", ContactAction.Messenger)
        assertEquals(ContactAction.Messenger to "abc:123", SlotTarget.parseContactId(id))
        assertEquals(id, SlotTarget.ContactTarget("abc:123", "Dana", ContactAction.Messenger).id)
    }

    @Test fun otherIdsAreNotContacts() {
        assertNull(SlotTarget.parseContactId("com.whatsapp/Main#0"))
        assertNull(SlotTarget.parseContactId("c:Fly:abc"))
    }
}
