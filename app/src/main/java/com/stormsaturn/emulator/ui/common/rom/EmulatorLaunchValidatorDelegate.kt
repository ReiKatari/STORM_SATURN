package com.stormsaturn.emulator.ui.common.rom

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.services.EmulatorLaunchPreconditionChecker
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch

class EmulatorLaunchValidatorDelegate(
    private val activity: FragmentActivity,
    private val callback: Callback,
) {
    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ValidatorEntryPoint {
        fun checker(): EmulatorLaunchPreconditionChecker
    }

    interface Callback {
        fun onRomValidated(rom: Rom)
        fun onValidationAborted()
    }

    fun validateRom(rom: Rom) {
        val checker = EntryPointAccessors.fromApplication(
            activity.applicationContext,
            ValidatorEntryPoint::class.java,
        ).checker()
        activity.lifecycleScope.launch {
            val ok = checker.canLaunchRom(rom)
            if (ok) callback.onRomValidated(rom) else callback.onValidationAborted()
        }
    }
}
