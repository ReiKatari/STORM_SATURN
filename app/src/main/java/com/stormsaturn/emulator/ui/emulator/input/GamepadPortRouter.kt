package com.stormsaturn.emulator.ui.emulator.input

/**
 * Pure port-routing coordinator mapping connected physical gamepads and virtual touch controls
 * to Sega Saturn Port 0 (Player 1) and Port 1 (Player 2).
 */
object GamepadPortRouter {

    fun resolvePortForDevice(
        deviceId: Int,
        connectedDeviceIds: List<Int>,
        swapPorts: Boolean = false,
    ): Int {
        val idx = connectedDeviceIds.indexOf(deviceId)
        val basePort = if (idx >= 1) 1 else 0
        return if (swapPorts) (1 - basePort) else basePort
    }

    fun swapPlayer1And2(port: Int): Int = if (port == 0) 1 else 0

    fun isPlayer2Port(port: Int): Boolean = port == 1

    fun combineMasksForPort(
        port: Int,
        activeVirtualPort: Int,
        touchMask: Int,
        physicalMaskP1: Int,
        physicalAxisMaskP1: Int,
        physicalComboMaskP1: Int,
        physicalMaskP2: Int,
        physicalAxisMaskP2: Int,
        physicalComboMaskP2: Int,
    ): Int {
        val touchContribution = if (port == activeVirtualPort) touchMask else 0
        return if (port == 0) {
            touchContribution or physicalMaskP1 or physicalAxisMaskP1 or physicalComboMaskP1
        } else {
            touchContribution or physicalMaskP2 or physicalAxisMaskP2 or physicalComboMaskP2
        }
    }
}
