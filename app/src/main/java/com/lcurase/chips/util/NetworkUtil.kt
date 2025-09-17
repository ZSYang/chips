package com.lcurase.chips.util

// util/NetworkUtil.kt
import android.content.Context
import android.net.ConnectivityManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.activity.ComponentActivity.CONNECTIVITY_SERVICE
import androidx.annotation.RequiresApi
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Collections

object NetworkUtil {
//    fun getLocalIpAddress(context: Context): String? {
//        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
//        val ipInt = wm.connectionInfo.ipAddress
//        return if (ipInt == 0) null else "${(ipInt and 0xff)}.${(ipInt shr 8 and 0xff)}.${(ipInt shr 16 and 0xff)}.${(ipInt shr 24 and 0xff)}"
//    }
//    fun getLocalIpAddress(context: Context): String? {
//        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
//        val networks = cm.getAllNetworks()
//        for (network in networks) {
//            val networkInfo = cm.getNetworkInfo(network) ?: continue
//            if (networkInfo.type == ConnectivityManager.TYPE_WIFI) {
//                val linkProperties = cm.getLinkProperties(network) ?: continue
//                for (route in linkProperties.routes) {
//                    if (route.isDefaultRoute && route.destination.address is Inet4Address) {
//                        val gateway = route.gateway
//                        if (gateway is Inet4Address) {
//                            val interfaceName = route.`interface`
//                            val ifc = NetworkInterface.getByName(interfaceName)
//                            for (addr in ifc.inetAddresses) {
//                                if (addr is Inet4Address && !addr.isLoopbackAddress) {
//                                    return addr.hostAddress
//                                }
//                            }
//                        }
//                    }
//                }
//            }
//        }
//        return null
//    }

    fun getLocalIpAddress(context: Context): String? {
        val cm = context.getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetworkInfo
        if (activeNetwork != null && activeNetwork.isConnectedOrConnecting) {
            try {
                val interfaces: List<NetworkInterface> =
                    Collections.list(NetworkInterface.getNetworkInterfaces())
                for (networkInterface in interfaces) {
                    if (!networkInterface.isUp || networkInterface.isLoopback) {
                        continue  // 忽略未激活和回环接口
                    }

                    val addresses: List<InetAddress> =
                        Collections.list(networkInterface.inetAddresses)
                    for (address in addresses) {
                        if (!address.isLoopbackAddress && address is Inet4Address) {
                            return address.getHostAddress().toString()
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return null
    }
}