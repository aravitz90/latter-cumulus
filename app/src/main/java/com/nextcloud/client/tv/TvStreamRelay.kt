/*
 * Latter Cumulus - Android TV app for Nextcloud servers, built on the Nextcloud Android client
 *
 * SPDX-FileCopyrightText: 2026 Ravitz Computers
 * SPDX-FileCopyrightText: 2026 aravitz90
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package com.nextcloud.client.tv

import com.nextcloud.common.NextcloudClient
import com.owncloud.android.datamodel.OCFile
import com.owncloud.android.lib.common.utils.Log_OC
import okhttp3.Request
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Lets the VLC player stream a file from the server. VLC can't add the
 * app's sign-in to its requests, so it asks this relay instead,
 * and the relay fetches through the app's own client, which adds it.
 *
 * It listens only on the TV's own loopback address, on a random port, and
 * answers only addresses carrying a random secret made fresh each time the
 * player opens; anything else gets a 404. Nothing is stored.
 */
class TvStreamRelay(private val client: NextcloudClient) {

    private val secret = ByteArray(SECRET_BYTES).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    private val files = ConcurrentHashMap<String, OCFile>()
    private val server = ServerSocket(0, BACKLOG, InetAddress.getByName(HOST))
    private val workers = Executors.newCachedThreadPool()

    @Volatile
    private var open = true

    init {
        workers.execute { acceptLoop() }
    }

    /** The address VLC can play [file] from. */
    fun urlFor(file: OCFile): String {
        val id = file.localId.toString()
        files[id] = file
        return "http://$HOST:${server.localPort}/$secret/$id"
    }

    fun close() {
        open = false
        try {
            server.close()
        } catch (_: IOException) {
        }
        workers.shutdownNow()
    }

    private fun acceptLoop() {
        while (open) {
            val socket = try {
                server.accept()
            } catch (e: SocketException) {
                return
            } catch (e: IOException) {
                Log_OC.w(TAG, "accept: ${e.message}")
                continue
            }
            try {
                workers.execute { serve(socket) }
            } catch (e: java.util.concurrent.RejectedExecutionException) {
                socket.close()
            }
        }
    }

    private fun serve(socket: Socket) {
        socket.use { s ->
            try {
                val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.ISO_8859_1))
                val requestLine = reader.readLine() ?: return
                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
                val parts = requestLine.split(' ')
                val method = parts.getOrNull(0).orEmpty()
                val path = parts.getOrNull(1).orEmpty().trimStart('/').split('/')
                val file = if (path.size == 2 && path[0] == secret) files[path[1]] else null
                val out = s.getOutputStream()
                if (file == null || (method != "GET" && method != "HEAD")) {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    return
                }
                relay(file, method, headers["range"], out)
            } catch (e: IOException) {
                // VLC closes connections it no longer needs when it seeks; that's normal.
                Log_OC.d(TAG, "relay ended: ${e.message}")
            }
        }
    }

    private fun relay(file: OCFile, method: String, range: String?, out: OutputStream) {
        val request = Request.Builder()
            .url(client.getFilesDavUri(file.remotePath))
            .header("Authorization", client.credentials)
            .apply { if (range != null) header("Range", range) }
            .apply { if (method == "HEAD") head() }
            .build()
        client.client.newCall(request).execute().use { response ->
            val head = StringBuilder("HTTP/1.1 ${response.code} ${response.message.ifEmpty { "OK" }}\r\n")
            listOf("Content-Type", "Content-Length", "Content-Range", "Accept-Ranges", "Last-Modified", "ETag").forEach { name ->
                response.header(name)?.let { head.append(name).append(": ").append(it).append("\r\n") }
            }
            if (response.header("Accept-Ranges") == null) head.append("Accept-Ranges: bytes\r\n")
            head.append("Connection: close\r\n\r\n")
            out.write(head.toString().toByteArray(Charsets.ISO_8859_1))
            if (method == "GET") response.body.byteStream().use { it.copyTo(out, BUFFER) }
            out.flush()
        }
    }

    companion object {
        private const val TAG = "TvStreamRelay"

        // Spelled out: Android's own loopback address is the IPv6 one, and VLC, asking 127.0.0.1, was refused.
        private const val HOST = "127.0.0.1"

        private const val SECRET_BYTES = 24
        private const val BACKLOG = 8
        private const val BUFFER = 256 * 1024
    }
}
