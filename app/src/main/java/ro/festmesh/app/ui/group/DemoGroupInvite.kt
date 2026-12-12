package ro.festmesh.app.ui.group

import java.util.UUID

// Keep demo invitations distinct from the real group key format defined in R3.
internal object DemoGroupInvite {
    private const val Prefix = "festmesh-demo:v1:"
    private val Token = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

    fun create(): String = Prefix + UUID.randomUUID()

    fun isValid(invitation: String): Boolean =
        invitation.startsWith(Prefix) && Token.matches(invitation.removePrefix(Prefix))
}
