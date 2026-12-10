package com.ismartcoding.plain.graphql

import com.ismartcoding.plain.features.dlna.sender.CastSnapshot
import com.ismartcoding.plain.models.Volume
import com.ismartcoding.plain.models.FileTask
import com.ismartcoding.plain.rust.graphql.GraphqlRequest

object Subscription {
    internal fun fileTasksChanged(): GraphqlRequest<List<FileTask>> = GraphqlRequest(
        "subscription { fileTasksChanged { ${Fragments.FILE_TASK} } }",
        field = "fileTasksChanged",
    )

    internal fun volumeChanged(): GraphqlRequest<List<Volume>> = GraphqlRequest(
        "subscription { volumeChanged { ${Fragments.VOLUME} } }", field = "volumeChanged",
    )

    internal fun dlnaSenderChanged(): GraphqlRequest<CastSnapshot> = GraphqlRequest(
        "subscription { dlnaSenderChanged { ${Fragments.DLNA_STATE} } }",
        field = "dlnaSenderChanged",
    )
}
