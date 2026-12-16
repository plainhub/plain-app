package com.ismartcoding.plain.ui.tools

import com.ismartcoding.plain.features.web.CameraControls
import com.ismartcoding.plain.rust.graphql.GraphqlClient
import com.ismartcoding.plain.rust.graphql.GraphqlRequest
import com.ismartcoding.plain.rust.graphql.variable
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
private data class CameraSession(val id: String)

internal class CameraApi(private val api: GraphqlClient) {
    suspend fun watch(play: suspend (String) -> Unit) {
        // Keep ownership of a successful reservation even if the page closes during start.
        var id: String? = null
        try {
            withContext(NonCancellable) {
                id = api.execute(GraphqlRequest<CameraSession>(
                    "mutation { startHardwareSession(type: CAMERA) { id } }", field = "startHardwareSession",
                )).id
            }
            currentCoroutineContext().ensureActive()
            play(checkNotNull(id))
        } finally {
            id?.let { session ->
                withContext(NonCancellable) {
                    api.execute(GraphqlRequest<Boolean>(
                        $$"mutation($id: ID!) { stopHardwareSession(id: $id) }",
                        mapOf(variable("id", session)), field = "stopHardwareSession",
                    ))
                }
            }
        }
    }

    suspend fun controls(id: String): CameraControls = api.execute(GraphqlRequest(
        $$"query($id: ID!) { cameraControls(id: $id) { $$CONTROL_FIELDS } }",
        mapOf(variable("id", id)), field = "cameraControls",
    ))

    suspend fun setZoom(id: String, percent: Int): CameraControls = api.execute(GraphqlRequest(
        $$"mutation($id: ID!, $zoom: Int!) { setCameraZoom(id: $id, zoomPercent: $zoom) { $$CONTROL_FIELDS } }",
        mapOf(variable("id", id), variable("zoom", percent)), field = "setCameraZoom",
    ))

    suspend fun setTorch(id: String, enabled: Boolean): CameraControls = api.execute(GraphqlRequest(
        $$"mutation($id: ID!, $enabled: Boolean!) { setCameraTorch(id: $id, enabled: $enabled) { $$CONTROL_FIELDS } }",
        mapOf(variable("id", id), variable("enabled", enabled)), field = "setCameraTorch",
    ))

    suspend fun requestKeyFrame(id: String): Boolean = api.execute(GraphqlRequest(
        $$"mutation($id: ID!) { requestCameraKeyFrame(id: $id) }",
        mapOf(variable("id", id)), field = "requestCameraKeyFrame",
    ))

    suspend fun switch(id: String, facing: String): CameraControls = api.execute(GraphqlRequest(
        $$"mutation($id: ID!, $facing: CameraFacing!) { setCameraFacing(id: $id, facing: $facing) { $$CONTROL_FIELDS } }",
        mapOf(variable("id", id), variable("facing", facing)), field = "setCameraFacing",
    ))
}

private const val CONTROL_FIELDS = "facing availableFacings minZoomPercent maxZoomPercent zoomPercent torchAvailable torch"
