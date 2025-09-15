package com.lcurase.chips.util

// util/NetworkUtil.kt
import android.content.Context
import android.net.wifi.WifiManager

object NetworkUtil {
    fun getLocalIpAddress(context: Context): String? {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
        val ipInt = wm.connectionInfo.ipAddress
        return if (ipInt == 0) null else "${(ipInt and 0xff)}.${(ipInt shr 8 and 0xff)}.${(ipInt shr 16 and 0xff)}.${(ipInt shr 24 and 0xff)}"
    }
}