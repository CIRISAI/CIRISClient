package ai.ciris.mobile.shared.models.federation

import ai.ciris.mobile.shared.models.capability.NodeEdition
import ai.ciris.mobile.shared.models.compareVersions

/**
 * CSD-133: View (a relayed snapshot of another owned node, `POST /v1/mesh/relay`) is offered only where the
 * relay is served. That is a node KNOWN to be edition 1 and at 0.5.245 or newer. Edition 2 (0.6) has no relay
 * and an unknown edition fails closed; the edition is read from `GET /v1/federation/conformance`, and the
 * version string only says how new an edition-1 node is, never which mesh it is on.
 */
fun offersViewNode(edition: NodeEdition, nodeVersion: String?): Boolean =
    edition == NodeEdition.EDITION_1 && compareVersions(nodeVersion ?: "0", "0.5.245") >= 0
