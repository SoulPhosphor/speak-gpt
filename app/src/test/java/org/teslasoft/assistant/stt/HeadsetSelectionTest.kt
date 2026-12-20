package org.teslasoft.assistant.stt

import android.media.AudioDeviceInfo
import org.junit.Assert.*
import org.junit.Test

class HeadsetSelectionTest {
    private data class Port(val id: Int, val address: String)
    private val headset = Port(7, "one")
    private val mic = Port(9, "one")
    private val other = Port(11, "two")

    @Test fun connectedBeforeStartPairsTheOutputWithADifferentInputId() {
        val output = MicRouteSelector.chooseOutput(listOf(other, headset), 7, null) { it.id }!!
        assertEquals(mic, MicRouteSelector.matchingInput(output.address, listOf(other, mic), 2) { it.address })
        assertTrue(MicRouteSelector.isHeadset(AudioDeviceInfo.TYPE_BLUETOOTH_SCO))
        assertTrue(MicRouteSelector.isHeadset(AudioDeviceInfo.TYPE_BLE_HEADSET))
        assertFalse(MicRouteSelector.isHeadset(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
    }

    @Test fun lateOutputThenLateInputAndDisconnect() {
        assertNull(MicRouteSelector.chooseOutput(emptyList<Port>(), 1, null) { it.id })
        val output = MicRouteSelector.chooseOutput(listOf(headset), 1, null) { it.id }!!
        assertNull(MicRouteSelector.matchingInput(output.address, emptyList<Port>(), 1) { it.address })
        assertEquals(headset, MicRouteSelector.chooseOutput(listOf(other, headset), 1, output.id) { it.id })
        assertEquals(mic, MicRouteSelector.matchingInput(output.address, listOf(mic), 1) { it.address })
        assertNull(MicRouteSelector.chooseOutput(emptyList<Port>(), output.id, output.id) { it.id })
    }

    @Test fun missingAddressesRequireAnUnambiguousPair() {
        assertEquals(mic, MicRouteSelector.matchingInput("", listOf(mic), 1) { it.address })
        assertNull(MicRouteSelector.matchingInput("", listOf(mic), 2) { it.address })
        assertNull(MicRouteSelector.matchingInput("", listOf(mic, other), 1) { it.address })
        assertNull(MicRouteSelector.matchingInput(headset.address, listOf(other), 1) { it.address })
    }
}
