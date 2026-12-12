package ro.festmesh.app.service

import ro.festmesh.app.data.LinkStatus

/**
 * Textul notificarii permanente a serviciului (etapa B). Kotlin pur.
 * Nu contine vechimea in secunde: notificarea se actualizeaza doar cand se schimba ceva vizibil
 * (gateway, numar de prieteni, eroare, focus), nu la fiecare secunda.
 */
object ServiceNotification {

    data class Content(val title: String, val text: String)

    fun content(status: LinkStatus, friends: Int): Content {
        val title = when {
            !status.running -> "FestMesh oprit"
            status.lastError != null -> "FestMesh: ${status.lastError}"
            status.gateway != null -> "FestMesh – conectat la ${status.gateway}"
            else -> "FestMesh – caut gateway-uri"
        }
        val who = when (friends) {
            0 -> "niciun prieten in grup inca"
            1 -> "1 prieten"
            else -> "$friends prieteni"
        }
        val text = who + if (status.running && status.focusActive) " · FOCUS (update la 4 s)" else ""
        return Content(title, text)
    }
}
