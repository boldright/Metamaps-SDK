package jp.metamaps.positioning.android

import java.util.UUID
import jp.metamaps.positioning.ReplayEvent

/**
 * Marks APIs that only Metamaps tooling uses. They are not part of the public SDK contract and
 * may change or disappear in any release.
 */
@RequiresOptIn(
    level = RequiresOptIn.Level.ERROR,
    message = "Internal Metamaps tooling API. It is not part of the public SDK contract.",
)
@Retention(AnnotationRetention.BINARY)
@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.CONSTRUCTOR,
)
annotation class MetamapsInternalApi

/**
 * Options that only Metamaps tooling sets.
 *
 * @property bleTest Requests the map's BLE test draft manifest and opens the map with `?bletest=1`.
 *   BLE test mode always enables beacon diagnostics.
 * @property diagnosticEventHandler Receives every normalized BLE, motion, and lifecycle event before
 *   it reaches the estimator. The handler must return promptly.
 * @property bleTestFacilityId The facility whose manifest the BLE test requests (`facility`). `null`
 *   lets the server use the group's first facility. Ignored without [bleTest]. The map view sets it
 *   from `additionalQuery["facility"]`, which selects the facility for the map.
 */
@MetamapsInternalApi
data class MetamapsInternalOptions(
    val bleTest: Boolean = false,
    val diagnosticEventHandler: ((ReplayEvent) -> Unit)? = null,
    val bleTestFacilityId: UUID? = null,
)
