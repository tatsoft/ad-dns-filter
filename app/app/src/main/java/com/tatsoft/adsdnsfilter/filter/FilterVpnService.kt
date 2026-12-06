package com.tatsoft.adsdnsfilter.filter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import com.tatsoft.adsdnsfilter.MainActivity
import com.tatsoft.adsdnsfilter.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class FilterVpnService : VpnService() {
    companion object {
        private const val TAG = "AdDnsFilter"
        private const val CHANNEL = "vpn_channel"
        private const val NOTIFICATION_ID = 1
        const val ACTION_START = "com.tatsoft.adsdnsfilter.START"
        const val ACTION_STOP = "com.tatsoft.adsdnsfilter.STOP"
        private const val PREFS = "filter"
        private const val KEY_UPSTREAM = "upstream"
        const val EXTRA_UPSTREAM = "upstream"
        private const val KEY_LOG = "blocked_log"
        private const val MAX_LOG = 200
        const val CLEAR_LOG_REQUEST = "clear_log_request"

        @JvmStatic
        var isRunning = false
    }

    private val running = AtomicBoolean(false)
    private var vpn: ParcelFileDescriptor? = null
    private var thread: Thread? = null
    private lateinit var prefs: SharedPreferences
    private var upstream = "8.8.8.8"
    private var fallbackDns: List<String> = emptyList()
    private val logLock = Any()
    private val blockedLog = ArrayDeque<Pair<String, Long>>()
    private val logExecutor = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "dns-log") }
    private var blockedCount = 0
    private var allowedCount = 0

    override fun onCreate() {
        super.onCreate()
        Blocklist.init(applicationContext)
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        upstream = prefs.getString(KEY_UPSTREAM, "8.8.8.8") ?: "8.8.8.8"
        logExecutor.scheduleWithFixedDelay({ persistLog() }, 2, 2, TimeUnit.SECONDS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                setStatus("stopping")
                stopLoop()
                stopForeground(Service.STOP_FOREGROUND_REMOVE)
                stopSelf()
                setStatus("stopped")
                return START_NOT_STICKY
            }
            ACTION_START -> {
                if (running.get()) return START_STICKY
                setStatus("starting")
                if (thread != null || vpn != null) stopLoop()
                if (prepare(this) != null) {
                    setStatus("waiting", applicationContext.getString(R.string.vpn_permission_required))
                    stopLoop()
                    return START_NOT_STICKY
                }
                startForeground(NOTIFICATION_ID, buildNotification())
                startLoop()
            }
        }
        return START_STICKY
    }

    private fun startLoop() {
        running.set(true)
        isRunning = true
        fallbackDns = try {
            val cm = getSystemService(ConnectivityManager::class.java)
            cm.activeNetwork?.let { net ->
                cm.getLinkProperties(net)?.dnsServers?.mapNotNull { it.hostAddress }
                    ?.filterNot { it.contains(':') } ?: emptyList()
            } ?: emptyList()
        } catch (t: Throwable) {
            emptyList()
        }
        val pfd = try {
            val builder = Builder()
                .setSession(applicationContext.getString(R.string.session))
                .addDisallowedApplication(packageName)
                .addAddress("10.0.0.2", 32)
                .addDnsServer(upstream)
                .addRoute(upstream, 32)
                .addRoute("8.8.4.4", 32)
                .addRoute("1.1.1.1", 32)
                .addRoute("1.0.0.1", 32)
                .addRoute("9.9.9.9", 32)
                .addRoute("149.112.112.112", 32)
            prefs.getStringSet("excluded_apps", emptySet())?.forEach { pkg ->
                runCatching { builder.addDisallowedApplication(pkg) }
            }
            builder.establish()
        } catch (t: Throwable) {
            Log.e(TAG, "establish failed", t)
            running.set(false)
            isRunning = false
            setStatus("failed", applicationContext.getString(R.string.failed_start, t.message ?: "unknown error"))
            stopForeground(true)
            stopSelf()
            return
        } ?: run {
            running.set(false)
            isRunning = false
            setStatus("failed", applicationContext.getString(R.string.failed_tunnel))
            stopForeground(true)
            stopSelf()
            return
        }
        vpn = pfd
        setStatus("running", applicationContext.getString(R.string.running_detail, upstream))
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val buf = ByteArray(65535)

        val t = Thread {
            Log.i(TAG, "filter loop started, upstream=$upstream")
            var handled = 0
            while (running.get()) {
                val len = try {
                    input.read(buf)
                } catch (t: Throwable) {
                    Log.w(TAG, "read ended", t)
                    break
                }
                if (len <= 0) continue
                val response = try {
                    handlePacket(buf, len)
                } catch (t: Throwable) {
                    Log.w(TAG, "packet failed", t)
                    null
                }
                if (response != null) {
                    try {
                        output.write(response)
                        output.flush()
                    } catch (t: Throwable) {
                        Log.w(TAG, "write failed", t)
                    }
                }
                if (++handled and 0x3F == 0) persistStats()
            }
            try { input.close(); output.close() } catch (_: Throwable) {}
            try { pfd.close() } catch (_: Throwable) {}
            if (vpn === pfd) vpn = null
            val wasRunning = running.getAndSet(false)
            isRunning = false
            stopForeground(true)
            if (Thread.currentThread() === thread && wasRunning) stopSelf()
            setStatus("stopped")
            Log.i(TAG, "filter loop stopped")
        }
        thread = t
        t.start()
    }

    private fun setStatus(code: String, detail: String = "") {
        prefs.edit().putString("status", code).putString("status_detail", detail).apply()
        Log.i(TAG, "status: $code — $detail")
    }

    private fun persistStats() {
        val total = blockedCount + allowedCount
        if (total == 0) return
        prefs.edit()
            .putInt("blocked", blockedCount)
            .putInt("allowed", allowedCount)
            .putLong("updated", System.currentTimeMillis())
            .apply()
    }

    private fun logBlocked(domain: String) {
        synchronized(logLock) {
            blockedLog.addLast(domain to System.currentTimeMillis())
            while (blockedLog.size > MAX_LOG) blockedLog.removeFirst()
        }
    }

    private fun persistLog() {
        if (prefs.getBoolean(CLEAR_LOG_REQUEST, false)) {
            synchronized(logLock) { blockedLog.clear() }
            prefs.edit().putBoolean(CLEAR_LOG_REQUEST, false).apply()
        }
        val arr = JSONArray()
        synchronized(logLock) {
            blockedLog.forEach { (d, t) -> arr.put(JSONObject().put("d", d).put("t", t)) }
        }
        prefs.edit().putString(KEY_LOG, arr.toString()).apply()
    }

    private fun handlePacket(buf: ByteArray, len: Int): ByteArray? {
        if (len < 20) return null
        if ((buf[0].toInt() and 0xF0) != 0x40) return null // IPv4 only for now
        val ihl = (buf[0].toInt() and 0x0F) * 4
        if (ihl < 20 || len < ihl + 8) return null
        if (buf[9].toInt() != 17) return null // UDP
        val dport = ((buf[ihl + 2].toInt() and 0xFF) shl 8) or (buf[ihl + 3].toInt() and 0xFF)
        if (dport != 53) return null
        val udpLen = ((buf[ihl + 4].toInt() and 0xFF) shl 8) or (buf[ihl + 5].toInt() and 0xFF)
        if (udpLen < 8 || ihl + udpLen > len) return null
        val payload = copyOfRange(buf, ihl + 8, ihl + udpLen)
        val query = Dns.parse(payload) ?: return null

        val blocked = Blocklist.isBlocked(query.qname)
        if (blocked) {
            blockedCount++
            logBlocked(query.qname)
            return respond(buf, ihl, Dns.buildBlocked(query))
        }
        val upstreamResponse = try {
            forward(query.raw)
        } catch (t: Throwable) {
            Log.w(TAG, "forward failed for ${query.qname}", t)
            null
        }
        if (upstreamResponse == null) {
            // Upstream DNS unavailable: drop the query instead of faking a block,
            // otherwise a transient DNS failure looks like the app blocks everything.
            return null
        }
        allowedCount++
        return respond(buf, ihl, upstreamResponse)
    }

    private fun respond(original: ByteArray, ihl: Int, dnsResponse: ByteArray): ByteArray {
        val out = original.copyOf()
        val total = ihl + 8 + dnsResponse.size
        out[2] = ((total shr 8) and 0xFF).toByte()
        out[3] = (total and 0xFF).toByte()
        for (i in 0..3) {
            val t = out[12 + i]
            out[12 + i] = out[16 + i]
            out[16 + i] = t
        }
        out[ihl] = original[ihl + 2]
        out[ihl + 1] = original[ihl + 3]
        out[ihl + 2] = original[ihl]
        out[ihl + 3] = original[ihl + 1]
        System.arraycopy(dnsResponse, 0, out, ihl + 8, dnsResponse.size)
        val newUdpLen = 8 + dnsResponse.size
        out[ihl + 4] = ((newUdpLen shr 8) and 0xFF).toByte()
        out[ihl + 5] = (newUdpLen and 0xFF).toByte()
        out[ihl + 6] = 0
        out[ihl + 7] = 0
        out[10] = 0
        out[11] = 0
        val cs = checksum(out, ihl)
        out[10] = ((cs shr 8) and 0xFF).toByte()
        out[11] = (cs and 0xFF).toByte()
        return out
    }

    private fun checksum(data: ByteArray, len: Int): Int {
        var sum = 0
        var i = 0
        while (i < len) {
            val hi = data[i].toInt() and 0xFF
            val lo = data[i + 1].toInt() and 0xFF
            sum += (hi shl 8) or lo
            i += 2
        }
        while (sum ushr 16 != 0) sum = (sum and 0xFFFF) + (sum ushr 16)
        return sum.inv() and 0xFFFF
    }

    private fun forward(query: ByteArray): ByteArray? {
        val candidates = (listOf(upstream) + fallbackDns + listOf(
            "8.8.4.4", "1.1.1.1", "1.0.0.1", "9.9.9.9",
            "149.112.112.112", "208.67.222.222", "208.67.220.220"
        )).filter { it.isNotBlank() }.distinct()
        val deadline = System.currentTimeMillis() + 4_000
        for (dns in candidates) {
            if (System.currentTimeMillis() > deadline) break
            val socket = DatagramSocket()
            try {
                socket.soTimeout = if (dns == upstream) 1_500 else 700
                protect(socket)
                val address = InetAddress.getByName(dns)
                socket.connect(address, 53)
                socket.send(DatagramPacket(query, query.size))
                val buffer = ByteArray(4096)
                val packet = DatagramPacket(buffer, buffer.size)
                socket.receive(packet)
                if (packet.length >= 12) return buffer.copyOf(packet.length)
            } catch (t: Throwable) {
                Log.w(TAG, "forward error via $dns", t)
            } finally {
                socket.close()
            }
        }
        return null
    }

    private fun stopLoop() {
        isRunning = false
        running.set(false)
        val t = thread
        try { vpn?.close() } catch (_: Throwable) {}
        vpn = null
        thread = null
        if (t != null) {
            try { t.join(1500) } catch (_: InterruptedException) {}
        }
        persistStats()
        stopForeground(Service.STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        stopLoop()
        persistLog()
        logExecutor.shutdown()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                CHANNEL,
                applicationContext.getString(R.string.notif_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val stop = Intent(this, FilterVpnService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle(applicationContext.getString(R.string.notif_title))
            .setContentText(applicationContext.getString(R.string.notif_text))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(open)
            .addAction(0, applicationContext.getString(R.string.notif_stop), stopPending)
            .build()
    }

    private fun copyOfRange(src: ByteArray, from: Int, to: Int): ByteArray {
        val out = ByteArray(to - from)
        System.arraycopy(src, from, out, 0, out.size)
        return out
    }
}
