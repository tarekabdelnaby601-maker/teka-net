package com.tarek.tekanet.gate

import com.tarek.tekanet.data.model.DeviceRole
import com.tarek.tekanet.data.model.LocalSession
import com.tarek.tekanet.ui.onboarding.GateDestination
import com.tarek.tekanet.ui.onboarding.gateDestination
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Where a launch lands.
 *
 * The regression this pins: a phone that kept a role but lost its family - a join that
 * stopped halfway, a family reset from the parent's side - was sent to the child's home,
 * which has no code entry and nothing to show. A phone with no family is a first run,
 * whatever role it remembers.
 */
class GateDestinationTest {

    private fun session(role: DeviceRole?, familyId: String?) =
        LocalSession(deviceId = "d", role = role, familyId = familyId)

    @Test
    fun `a fresh install lands on the code entry`() {
        assertEquals(GateDestination.Onboarding, gateDestination(LocalSession(), unlocked = false))
    }

    @Test
    fun `a parent with no code lands on the dashboard, not on a lock`() {
        // The lock is optional: with nothing set there is nothing to ask for, and the gate
        // asking anyway turned "خلي لوحة البداية بدون باسورد" into a compulsory code.
        assertEquals(
            GateDestination.ParentHome,
            gateDestination(
                session(DeviceRole.PARENT, "f"),
                unlocked = false,
                hasCode = false,
            ),
        )
    }

    @Test
    fun `a parent with a code still lands on the lock`() {
        assertEquals(
            GateDestination.ParentLock,
            gateDestination(
                session(DeviceRole.PARENT, "f"),
                unlocked = false,
                hasCode = true,
            ),
        )
    }

    @Test
    fun `a child with no family lands on the code entry`() {
        assertEquals(
            GateDestination.Onboarding,
            gateDestination(session(DeviceRole.CHILD, null), unlocked = false),
        )
        assertEquals(
            GateDestination.Onboarding,
            gateDestination(session(DeviceRole.CHILD, ""), unlocked = false),
        )
    }

    @Test
    fun `a parent with no family lands on the code entry`() {
        assertEquals(
            GateDestination.Onboarding,
            gateDestination(session(DeviceRole.PARENT, null), unlocked = true),
        )
    }

    @Test
    fun `a paired child lands on the child home`() {
        assertEquals(
            GateDestination.ChildHome,
            gateDestination(session(DeviceRole.CHILD, "fam"), unlocked = false),
        )
    }

    @Test
    fun `a paired parent is asked for the code before the dashboard`() {
        assertEquals(
            GateDestination.ParentLock,
            gateDestination(session(DeviceRole.PARENT, "fam"), unlocked = false),
        )
        assertEquals(
            GateDestination.ParentHome,
            gateDestination(session(DeviceRole.PARENT, "fam"), unlocked = true),
        )
    }
}
