package com.shieldlauncher.tv.data

import android.util.Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class Call(val address: String, val headers: Map<String, String>, val post: Boolean, val timeout: Int)

internal fun httpGet(address: String): ByteArray? = http(Call(address, emptyMap(), post = false, timeout = 8_000))

/** Null on any failure. Addresses and headers are never logged: some carry a key. */
internal fun http(call: Call): ByteArray? = try {
    val connection = URL(call.address).openConnection() as HttpURLConnection
    connection.connectTimeout = call.timeout
    connection.readTimeout = call.timeout
    if (call.post) connection.requestMethod = "POST"
    // Sign-in headers must not follow a redirect to somewhere else.
    if (call.headers.isNotEmpty()) connection.instanceFollowRedirects = false
    call.headers.forEach(connection::setRequestProperty)
    if (connection.responseCode in 200..299) {
        connection.inputStream.use { it.readBytes() }
    } else {
        Log.i("Http", "${connection.url.host} answered ${connection.responseCode}")
        connection.disconnect()
        null
    }
} catch (e: IOException) {
    Log.i("Http", "No answer: ${e.javaClass.simpleName}")
    null
}
