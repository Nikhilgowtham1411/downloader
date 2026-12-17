package com.nikhil.stash

import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * Tiny proxy that lives inside the app (127.0.0.1 only, nothing is logged or stored).
 * Some networks reset HTTPS connections to certain sites by reading the site name in the first
 * TLS packet. This proxy sends that first packet in small pieces and looks names up over
 * encrypted DNS, which gets past that kind of block without any VPN.
 */
object LocalProxy {
    @Volatile var port = 0
        private set
    private val dnsCache = ConcurrentHashMap<String, InetAddress>()

    @Synchronized
    fun start() {
        if (port != 0) return
        val ss = ServerSocket(0, 64, InetAddress.getByName("127.0.0.1"))
        port = ss.localPort
        thread(isDaemon = true, name = "stash-proxy") {
            while (true) {
                val c = try { ss.accept() } catch (_: Throwable) { break }
                thread(isDaemon = true) { handle(c) }
            }
        }
    }

    val url: String get() = "http://127.0.0.1:$port"

    private fun readHeader(inp: InputStream): String? {
        val sb = StringBuilder()
        var last4 = 0
        while (sb.length < 16384) {
            val b = inp.read()
            if (b < 0) return null
            sb.append(b.toChar())
            last4 = (last4 shl 8) or b
            if (last4 == 0x0D0A0D0A) return sb.toString()
        }
        return null
    }

    private fun handle(c: Socket) {
        var remote: Socket? = null
        try {
            c.tcpNoDelay = true
            val cin = c.getInputStream(); val cout = c.getOutputStream()
            val head = readHeader(cin) ?: return
            val first = head.substringBefore("\r\n")
            val parts = first.split(" ")
            if (parts.size < 3) return
            val method = parts[0]
            if (method.equals("CONNECT", true)) {
                val host = parts[1].substringBeforeLast(":")
                val p = parts[1].substringAfterLast(":").toIntOrNull() ?: 443
                remote = connect(host, p)
                cout.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray()); cout.flush()
                val buf = ByteArray(16384)
                val n = cin.read(buf)
                if (n <= 0) return
                val rout = remote.getOutputStream()
                if (p == 443 && buf[0] == 0x16.toByte() && n > 10) {
                    // TLS ClientHello: send in tiny pieces so the site name is never in one packet
                    rout.write(buf, 0, 1); rout.flush(); Thread.sleep(3)
                    var i = 1
                    while (i < n) {
                        val len = minOf(24, n - i)
                        rout.write(buf, i, len); rout.flush(); Thread.sleep(2)
                        i += len
                    }
                } else { rout.write(buf, 0, n); rout.flush() }
            } else {
                // plain http through proxy: rewrite absolute URL to path
                val u = URL(parts[1])
                val p = if (u.port > 0) u.port else 80
                remote = connect(u.host, p)
                val path = (u.path.ifEmpty { "/" }) + (if (u.query != null) "?${u.query}" else "")
                val rest = head.substringAfter("\r\n")
                remote.getOutputStream().write("$method $path ${parts[2]}\r\n$rest".toByteArray())
                remote.getOutputStream().flush()
            }
            val r = remote
            val t = thread(isDaemon = true) { pipe(r.getInputStream(), cout) ; try { c.close() } catch (_: Throwable) {} }
            pipe(cin, r.getOutputStream())
            try { r.close() } catch (_: Throwable) {}
            t.join(1000)
        } catch (_: Throwable) {
        } finally {
            try { c.close() } catch (_: Throwable) {}
            try { remote?.close() } catch (_: Throwable) {}
        }
    }

    private fun pipe(i: InputStream, o: OutputStream) {
        val b = ByteArray(32768)
        try {
            while (true) {
                val n = i.read(b)
                if (n < 0) break
                o.write(b, 0, n); o.flush()
            }
        } catch (_: Throwable) {}
    }

    private fun connect(host: String, port: Int): Socket {
        var lastErr: Throwable? = null
        for (addr in addresses(host)) {
            try {
                val s = Socket()
                s.tcpNoDelay = true
                s.connect(InetSocketAddress(addr, port), 15000)
                return s
            } catch (e: Throwable) { lastErr = e }
        }
        throw lastErr ?: java.net.UnknownHostException(host)
    }

    private fun addresses(host: String): List<InetAddress> {
        val out = ArrayList<InetAddress>()
        dnsCache[host]?.let { out.add(it) }
        if (out.isEmpty()) doh(host)?.let { dnsCache[host] = it; out.add(it) }
        try { out.addAll(InetAddress.getAllByName(host)) } catch (_: Throwable) {}
        return out
    }

    /** Encrypted DNS lookup (Cloudflare) so a network can't hand back a fake address. */
    private fun doh(host: String): InetAddress? = try {
        val c = URL("https://1.1.1.1/dns-query?name=$host&type=A").openConnection() as HttpURLConnection
        c.connectTimeout = 5000; c.readTimeout = 5000
        c.setRequestProperty("accept", "application/dns-json")
        val j = JSONObject(c.inputStream.bufferedReader().readText())
        val a = j.optJSONArray("Answer")
        var ip: String? = null
        if (a != null) for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            if (o.optInt("type") == 1) { ip = o.getString("data"); break }
        }
        if (ip != null) InetAddress.getByName(ip) else null
    } catch (_: Throwable) { null }
}
