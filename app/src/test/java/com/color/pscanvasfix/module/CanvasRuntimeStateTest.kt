package com.color.pscanvasfix.module

import com.color.pscanvasfix.diagnostic.ModuleRuntimeState
import io.github.libxposed.service.HookedTarget
import org.junit.Assert.assertEquals
import org.junit.Test

class CanvasRuntimeStateTest {
    @Test fun noProcessWaitsForLaunch() {
        assertEquals(ModuleRuntimeState.TARGET_WAITING_RESTART, canvasRuntimeState(null))
    }

    @Test fun frameworkDistinguishesSameVersionReinstalls() {
        assertEquals(ModuleRuntimeState.ACTIVE, canvasRuntimeState(HookedTarget.State.UP_TO_DATE))
        assertEquals(ModuleRuntimeState.STALE, canvasRuntimeState(HookedTarget.State.STALE))
    }

    @Test fun reloadAndFailureHaveDistinctStates() {
        assertEquals(ModuleRuntimeState.RELOADING, canvasRuntimeState(HookedTarget.State.RELOADING))
        assertEquals(ModuleRuntimeState.FAILED, canvasRuntimeState(HookedTarget.State.FAILED))
    }
}
