package com.pulseplayer.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import okhttp3.OkHttpClient
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.dnsoverhttps.DnsOverHttps
import java.util.concurrent.TimeUnit

/** App-scoped DNS for native Media3 streams, not a device VPN or WebView DNS override. */
@UnstableApi
internal object NetworkPrivacy {
    private const val ENDPOINT = "https://dns.adguard-dns.com/dns-query"
    private const val KEY = "native_doh"
    private fun prefs(context: Context) = context.getSharedPreferences("network_privacy", Context.MODE_PRIVATE)
    private val systemClient by lazy {
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS).followSslRedirects(false).build()
    }
    private val privateDns by lazy {
        val bootstrap = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS).followRedirects(false).build()
        DnsOverHttps.Builder().client(bootstrap).url(ENDPOINT.toHttpUrl()).build()
    }
    private fun enabled(context: Context) = prefs(context).getBoolean(KEY, true)

    fun mediaSourceFactory(context: Context): DefaultMediaSourceFactory {
        // Use local system data sources for content/file URIs; only HTTP media uses DoH.
        val app = context.applicationContext
        val client = systemClient.newBuilder().dns(object : Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> =
                if (enabled(app)) privateDns.lookup(hostname) else Dns.SYSTEM.lookup(hostname)
        }).build()
        return DefaultMediaSourceFactory(DefaultDataSource.Factory(context, OkHttpDataSource.Factory(client)))
    }

    fun settings(activity: Activity) {
        AlertDialog.Builder(activity).setTitle("Native network privacy")
            .setMessage("AdGuard DNS-over-HTTPS filters DNS requests for DNS lookups in native media players. It does not change Android Private DNS, affect provider WebViews, or remove all ads. If a stream fails, select System DNS and retry the stream.")
            .setSingleChoiceItems(arrayOf("Auto · AdGuard DNS", "System DNS"), if (enabled(activity)) 0 else 1) { dialog, index ->
                prefs(activity).edit().putBoolean(KEY, index == 0).apply()
                dialog.dismiss()
                android.widget.Toast.makeText(activity, "Applies to new DNS lookups", android.widget.Toast.LENGTH_LONG).show()
            }.setNegativeButton("Close", null).show()
    }
}
