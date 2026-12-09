import kotlinx.coroutines.*
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ServerSocket

/*
 * Checks of the flicker of Snapcast commands.
 *
 * The fake server in here copies the real one in the detail that matters: for
 * each command it FIRST sends back a snapshot of the state taken before the
 * command arrived, then applies it, then confirms it. That is the race that
 * made volume and mute jump back and forth, and the only way to test it is to
 * reproduce it.
 *
 * The commands are given several times in a row on purpose: the fault showed
 * from the second one on, not on the first.
 */

private var snapOvFailures = 0

private fun ovCheck(n: String, c: Boolean, d: String = "") {
    if (c) println("  ok   $n")
    else {
        println("  FAIL $n ${if (d.isNotBlank()) "-> $d" else ""}")
        snapOvFailures++
    }
}

private fun ovStatusJson(percent: Int, muted: Boolean) = """
{"id":1,"jsonrpc":"2.0","result":{"server":{
 "groups":[{"clients":[
   {"config":{"instance":1,"latency":0,"name":"Kitchen","volume":{"muted":$muted,"percent":$percent}},
    "connected":true,
    "host":{"arch":"x86_64","ip":"10.0.0.1","mac":"aa:01","name":"kitchen","os":"Linux"},
    "id":"aa:01","snapclient":{"name":"Snapclient","protocolVersion":2,"version":"0.27.0"}}],
   "id":"g-1","muted":false,"name":"Ground floor","stream_id":"default"}],
 "server":{"host":{"name":"fake"},"snapserver":{"version":"0.27.0"}},
 "streams":[{"id":"default","status":"playing","uri":{"raw":"pipe:///x"}}]}}}
""".trimIndent().replace("\n", "")

/**
 * Fake control server that behaves BADLY on purpose: after a command it sends
 * back an old snapshot of the state, which is exactly what causes the flicker.
 *
 * Its confirmations go out in the order of the commands, as a real snapserver
 * sends them (it handles one request at a time, on one TCP connection). They
 * used to go out from one coroutine each with the same delay, so two commands
 * in a row could be confirmed in the opposite order: a fake fault, not one of
 * the client.
 */
private class FakeSnapControlServer(private val confirmDelayMs: Long = 120L) {
    val socket = ServerSocket(0)
    val port: Int get() = socket.localPort
    @Volatile var setVolumeCount = 0
    @Volatile private var vol = 74
    @Volatile private var muted = false
    private var out: OutputStreamWriter? = null
    // One thread, so confirmations with the same delay go out in FIFO order.
    private val confirmer = java.util.concurrent.Executors.newSingleThreadScheduledExecutor()

    fun start(scope: CoroutineScope) = scope.launch(Dispatchers.IO) {
        val client = socket.accept()
        val w = OutputStreamWriter(client.getOutputStream(), Charsets.UTF_8)
        out = w
        val r = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
        while (isActive) {
            val line = r.readLine() ?: break
            when {
                line.contains("Server.GetStatus") -> send(ovStatusJson(vol, muted))
                line.contains("Client.SetVolume") -> {
                    setVolumeCount++
                    val p = Regex(""""percent":(\d+)""").find(line)?.groupValues?.get(1)?.toInt() ?: vol
                    val m = line.contains(""""muted":true""")
                    // The late snapshot: it STILL carries the old values.
                    send(ovStatusJson(vol, muted))
                    vol = p; muted = m
                    confirmer.schedule(Runnable {
                        send("""{"jsonrpc":"2.0","method":"Client.OnVolumeChanged","params":{"id":"aa:01","volume":{"muted":$m,"percent":$p}}}""")
                    }, confirmDelayMs, java.util.concurrent.TimeUnit.MILLISECONDS)
                }
            }
        }
    }

    fun send(msg: String) {
        val w = out ?: return
        synchronized(w) { w.write(msg); w.write("\r\n"); w.flush() }
    }

    fun pushStaleSnapshot() = send(ovStatusJson(vol, muted))

    fun close() { confirmer.shutdownNow(); runCatching { socket.close() } }
}

fun snapcastOverlayChecks() = runBlocking {
    println("== snapcast client: command echo race ==")
    val server = FakeSnapControlServer()
    val scope = CoroutineScope(Dispatchers.IO)
    server.start(scope)

    val seen = java.util.Collections.synchronizedList(mutableListOf<Int>())
    var last: SnapControlStatus? = null
    val client = SnapcastControlClient("127.0.0.1", server.port) { st ->
        last = st
        st.status.client("aa:01")?.let { seen.add(it.volumePercent) }
    }
    client.start(scope)

    withTimeoutOrNull(4000) { while (last?.state != SnapControlState.CONNECTED) delay(30) }
    ovCheck("connected to the fake server", last?.state == SnapControlState.CONNECTED, "state=${last?.state}")
    ovCheck("initial volume read", last?.status?.client("aa:01")?.volumePercent == 74,
        "${last?.status?.client("aa:01")?.volumePercent}")

    // -- FIRST command ---------------------------------------------------------
    seen.clear()
    client.setClientVolume("aa:01", 20, false)
    withTimeoutOrNull(2000) { while (server.setVolumeCount < 1) delay(20) }
    delay(500)
    ovCheck("1st command: no return to the old value", seen.none { it == 74 },
        "published values: ${seen.toList()}")
    ovCheck("1st command: stays on the commanded value",
        last?.status?.client("aa:01")?.volumePercent == 20,
        "${last?.status?.client("aa:01")?.volumePercent}")

    // -- SECOND command: this is where the fault showed -------------------------
    seen.clear()
    client.setClientVolume("aa:01", 50, false)
    withTimeoutOrNull(2000) { while (server.setVolumeCount < 2) delay(20) }
    delay(500)
    ovCheck("2nd command: no return to the previous value", seen.none { it == 20 },
        "published values: ${seen.toList()}")
    ovCheck("2nd command: stays on the commanded value",
        last?.status?.client("aa:01")?.volumePercent == 50,
        "${last?.status?.client("aa:01")?.volumePercent}")

    // -- THIRD, right after the second, with no pause --------------------------
    seen.clear()
    client.setClientVolume("aa:01", 80, false)
    client.setClientVolume("aa:01", 35, false)
    withTimeoutOrNull(2000) { while (server.setVolumeCount < 4) delay(20) }
    delay(600)
    ovCheck("two commands in a row: the last one wins",
        last?.status?.client("aa:01")?.volumePercent == 35,
        "${last?.status?.client("aa:01")?.volumePercent}")

    // -- An old snapshot that arrives on its own --------------------------------
    seen.clear()
    client.setClientVolume("aa:01", 10, false)
    delay(30)
    server.pushStaleSnapshot()
    delay(500)
    ovCheck("a snapshot on its own does not go back", seen.none { it == 35 },
        "published values: ${seen.toList()}")

    // -- Mute, twice in a row ---------------------------------------------------
    client.setClientVolume("aa:01", 10, true)
    delay(400)
    ovCheck("1st mute applied", last?.status?.client("aa:01")?.muted == true)
    client.setClientVolume("aa:01", 10, false)
    delay(400)
    ovCheck("2nd mute (unmute) applied", last?.status?.client("aa:01")?.muted == false,
        "muted=${last?.status?.client("aa:01")?.muted}")
    client.setClientVolume("aa:01", 10, true)
    delay(400)
    ovCheck("3rd mute applied", last?.status?.client("aa:01")?.muted == true,
        "muted=${last?.status?.client("aa:01")?.muted}")

    // -- The group --------------------------------------------------------------
    client.setGroupMute("g-1", true)
    delay(300)
    ovCheck("group mute does not go back",
        last?.status?.groups?.first()?.muted == true)

    client.stop(); scope.cancel(); server.close()
    delay(200)
    if (snapOvFailures > 0) {
        println("  $snapOvFailures checks failed")
        kotlin.system.exitProcess(1)
    }
}
