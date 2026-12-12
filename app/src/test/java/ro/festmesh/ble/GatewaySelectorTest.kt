package ro.festmesh.ble

import android.bluetooth.BluetoothDevice
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Histerezisul de alegere. Scorurile se pun direct; aici testam doar choose().
 */
class GatewaySelectorTest {

    // BluetoothDevice nu are constructor public; alegerea nu-l foloseste, deci ajunge o instanta goala.
    private val device: BluetoothDevice = run {
        val f = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = f.get(null)
        unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
            .invoke(unsafe, BluetoothDevice::class.java) as BluetoothDevice
    }

    private fun gw(name: String) = Gateway(device, name).apply { this.name = name; win = listOf(-50) }

    private val a = gw("46E8")
    private val b = gw("CAB4")
    private val c = gw("CA00")
    private val all = mapOf(a.addr to a, b.addr to b, c.addr to c)

    private fun GatewaySelector.pick(scores: Map<Gateway, Double>): Gateway {
        scores.forEach { (g, s) -> g.score = s }
        return choose(all.values.sortedByDescending { it.score }, all)
    }

    @Test
    fun staysOnCurrentWhenOthersAreOnlySlightlyBetter() {
        val s = GatewaySelector {}.apply { currentAddr = a.addr }
        assertSame(a, s.pick(mapOf(a to -50.0, b to -47.0, c to -60.0)))
        assertSame(a, s.pick(mapOf(a to -50.0, b to -46.0, c to -60.0)))
    }

    @Test
    fun switchesAfterTwoScansEvenIfTheWinnerChanges() {
        // scenariul din teste (15:27): CAB4 castiga o scanare, CA00 urmatoarea; inainte ramanea pe 46E8
        val s = GatewaySelector {}.apply { currentAddr = a.addr }
        assertSame(a, s.pick(mapOf(a to -50.0, b to -42.0, c to -48.0)))
        assertSame(c, s.pick(mapOf(a to -50.0, b to -47.0, c to -41.0)))
    }

    @Test
    fun switchesImmediatelyWhenMuchBetter() {
        val s = GatewaySelector {}.apply { currentAddr = a.addr }
        assertSame(b, s.pick(mapOf(a to -60.0, b to -44.0, c to -70.0)))
    }

    @Test
    fun streakResetsWhenCurrentIsCompetitiveAgain() {
        val s = GatewaySelector {}.apply { currentAddr = a.addr }
        assertSame(a, s.pick(mapOf(a to -50.0, b to -43.0, c to -60.0)))
        assertSame(a, s.pick(mapOf(a to -50.0, b to -48.0, c to -60.0))) // nu mai e depasit cu 5 dB
        assertSame(a, s.pick(mapOf(a to -50.0, b to -43.0, c to -60.0))) // numaratoarea a luat-o de la 1
    }

    @Test
    fun switchesImmediatelyWhenCurrentDisappears() {
        val s = GatewaySelector {}.apply { currentAddr = a.addr }
        a.win = emptyList()
        assertSame(b, s.choose(listOf(b, c).onEach { it.score = if (it === b) -45.0 else -55.0 }, all))
    }
}
