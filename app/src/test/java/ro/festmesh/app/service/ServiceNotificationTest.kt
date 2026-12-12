package ro.festmesh.app.service

import org.junit.Assert.assertEquals
import org.junit.Test
import ro.festmesh.app.data.LinkStatus

class ServiceNotificationTest {

    private fun st(running: Boolean = true, gw: String? = "FestGW-C2F0", ago: Int? = 3, err: String? = null, focus: Boolean = false) =
        LinkStatus(running, gw, ago, err, focus)

    @Test
    fun conectat_cuPrieteni() {
        val c = ServiceNotification.content(st(), 2)
        assertEquals("FestMesh – conectat la FestGW-C2F0", c.title)
        assertEquals("2 prieteni", c.text)
    }

    @Test
    fun singular_siNiciunPrieten() {
        assertEquals("1 prieten", ServiceNotification.content(st(), 1).text)
        assertEquals("niciun prieten in grup inca", ServiceNotification.content(st(), 0).text)
    }

    @Test
    fun eroareaAreprioritate() {
        assertEquals("FestMesh: niciun gateway in raza",
            ServiceNotification.content(st(err = "niciun gateway in raza"), 1).title)
    }

    @Test
    fun faraGatewayInca_siOprit() {
        assertEquals("FestMesh – caut gateway-uri", ServiceNotification.content(st(gw = null), 0).title)
        assertEquals("FestMesh oprit", ServiceNotification.content(st(running = false, focus = true), 0).title)
        assertEquals("niciun prieten in grup inca", ServiceNotification.content(st(running = false, focus = true), 0).text)
    }

    @Test
    fun focus() {
        assertEquals("1 prieten · FOCUS (update la 4 s)", ServiceNotification.content(st(focus = true), 1).text)
    }

    @Test
    fun vechimeaInSecunde_nuSchimbaTextul() {
        // altfel notificarea s-ar redesena in fiecare secunda
        assertEquals(ServiceNotification.content(st(ago = 1), 1), ServiceNotification.content(st(ago = 29), 1))
    }
}
