@file:OptIn(MetamapsInternalApi::class)

package jp.metamaps.mapview

import java.util.UUID
import jp.metamaps.MetamapsError
import jp.metamaps.MetamapsUserAction
import jp.metamaps.positioning.android.MetamapsInternalApi
import jp.metamaps.positioning.android.MetamapsInternalOptions
import jp.metamaps.positioning.android.MotionHeadingReading
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BridgeProtocolTests {
    private val mapId = UUID.fromString("2dc9584e-e695-41ac-9111-ca36514df0a1")
    private val groupId = UUID.fromString("13addae1-88c2-4a4f-9764-948687bf567d")

    @Test
    fun handshakePinsMapGroupAndSequence() {
        val validator = BridgeValidator(groupId)
        val ready = validator.validate(
            BridgeEnvelope(
                BridgeEnvelope.SCHEMA,
                "1.0",
                "map.ready",
                mapId,
                groupId,
                1,
                mapOf("configRevision" to "42", "manifestRevision" to 7),
            ),
        )
        assertEquals(mapId, ready?.mapId)
        assertEquals(groupId, ready?.groupId)
        assertEquals(7, ready?.manifestRevision)
        assertFalse(validator.handshakeComplete)
        assertTrue(validator.completeHandshake(requireNotNull(ready)))
        assertTrue(validator.handshakeComplete)

        validator.validate(
            BridgeEnvelope(
                BridgeEnvelope.SCHEMA,
                "1.1",
                "map.floorChanged",
                mapId,
                groupId,
                2,
                emptyMap(),
            ),
        )
        val failure = assertFailsWith<MetamapsError> {
            validator.validate(
                BridgeEnvelope(
                    BridgeEnvelope.SCHEMA,
                    "1.1",
                    "map.floorChanged",
                    mapId,
                    groupId,
                    2,
                    emptyMap(),
                ),
            )
        }
        assertEquals(MetamapsError.Code.BRIDGE_HANDSHAKE_FAILED, failure.code)
        validator.reset()
        assertFalse(validator.handshakeComplete)
    }

    @Test
    fun rejectsAnotherGroupAndMalformedVersion() {
        val otherGroup = UUID.fromString("f536d79f-cdf2-4981-8c0b-b40ec3984311")
        assertEquals(
            MetamapsError.Code.BRIDGE_MAP_MISMATCH,
            assertFailsWith<MetamapsError> {
                BridgeValidator(groupId).validate(
                    BridgeEnvelope(
                        BridgeEnvelope.SCHEMA,
                        "1.0",
                        "map.ready",
                        mapId,
                        otherGroup,
                        1,
                        emptyMap(),
                    ),
                )
            }.code,
        )
        assertEquals(
            MetamapsError.Code.BRIDGE_UNSUPPORTED,
            assertFailsWith<MetamapsError> {
                BridgeValidator(groupId).validate(
                    BridgeEnvelope(
                        BridgeEnvelope.SCHEMA,
                        "1",
                        "map.ready",
                        mapId,
                        groupId,
                        1,
                        emptyMap(),
                    ),
                )
            }.code,
        )
    }

    /** The facility that `additionalQuery` adds to the map URL must also reach the manifest request. */
    @Test
    fun bleTestFacilityFollowsAdditionalQuery() {
        val facility = UUID.fromString("33333333-3333-4333-8333-333333333333")
        fun configuration(bleTest: Boolean, facility: String) =
            MetamapsMapViewConfiguration(mapSlug = "office", additionalQuery = mapOf("facility" to facility))
                .withInternalOptions(MetamapsInternalOptions(bleTest = bleTest))
                .positioningConfiguration
                .internalOptions
                .bleTestFacilityId

        assertEquals(facility, configuration(bleTest = true, facility = facility.toString().uppercase()))
        assertNull(configuration(bleTest = false, facility = facility.toString()))
        assertNull(configuration(bleTest = true, facility = "1-1-1-1-1"))
    }

    @Test
    fun bleTestModeAddsDedicatedUrlFlagWithoutChangingStandardUrls() {
        val standard = buildMetamapsMapUrl(
            MetamapsMapViewConfiguration(mapSlug = "office", language = "ja"),
        )
        val bleTest = buildMetamapsMapUrl(
            MetamapsMapViewConfiguration(mapSlug = "office", language = "ja")
                .withInternalOptions(MetamapsInternalOptions(bleTest = true)),
        )
        assertFalse(standard.query.orEmpty().split("&").contains("bletest=1"))
        assertTrue(bleTest.query.orEmpty().split("&").contains("bletest=1"))
        assertFalse(
            MetamapsMapViewConfiguration(mapSlug = "office")
                .positioningConfiguration
                .internalOptions
                .bleTest,
        )
        assertTrue(bleTestConfiguration().positioningConfiguration.internalOptions.bleTest)
        assertTrue(bleTestConfiguration().positioningConfiguration.beaconDiagnosticsEnabled)
    }

    @Test
    fun beaconSignalBridgePayloadUsesTheSchemaArrayShape() {
        val payload: List<Map<String, Any?>> = emptyList<jp.metamaps.positioning.android.BeaconSignalReading>()
            .toBridgePayload()
        assertTrue(payload.isEmpty())
    }

    @Test
    fun mapErrorIsARecoverableOperationFailureWithTheRuntimeCode() {
        fun mapError(payload: Map<String, Any?>?) =
            BridgeEnvelope(BridgeEnvelope.SCHEMA, "1.4", "map.error", null, null, 1, payload)

        // Not a load failure: a host that reloads on WEB_CONTENT_LOAD_FAILED must not reload for an unknown spot.
        val error = mapError(
            mapOf("code" to "spot_not_found", "message" to "The requested map operation could not be completed."),
        ).mapOperationError
        assertEquals(MetamapsError.Code.MAP_OPERATION_FAILED, error.code)
        assertTrue(error.recoverable)
        assertEquals(MetamapsUserAction.NONE, error.userAction)
        assertEquals("map.error: spot_not_found", error.debugDetail)
        assertEquals("unknown", mapError(mapOf("code" to "<b>x</b>")).mapErrorCode)
        assertEquals("unknown", mapError(null).mapErrorCode)
    }

    @Test
    fun shareRequestSendsTheTitleAndTheUrlAsTheWebMapCopiesThem() {
        fun share(payload: Map<String, Any?>) =
            BridgeEnvelope(BridgeEnvelope.SCHEMA, "1.6", "map.share", mapId, groupId, 1, payload).shareRequest

        val spotUrl = "https://metamaps.jp/d/demo?spot=6Y6SSBY5"
        assertEquals("Demo - Cafe\n$spotUrl", share(mapOf("url" to spotUrl, "text" to "Demo - Cafe"))?.body)
        val pinUrl = "https://metamaps.jp/d/demo?pin=35.6812362,139.7671248&floor=1F"
        assertEquals(pinUrl, share(mapOf("url" to pinUrl))?.body)
        assertNull(share(mapOf("url" to "javascript:alert(1)")))
        assertNull(share(mapOf("url" to spotUrl, "text" to 3)))
    }

    @Test
    fun motionHeadingBridgePayloadKeepsLocalHeadingAndAccuracy() {
        assertEquals(
            mapOf(
                "localHeadingDeg" to 62.0,
                "magneticFieldAccuracy" to "high",
            ),
            MotionHeadingReading(62.0, "high").toPayload(),
        )
    }

    private fun bleTestConfiguration() = MetamapsMapViewConfiguration(mapSlug = "office")
        .withInternalOptions(MetamapsInternalOptions(bleTest = true))
}
