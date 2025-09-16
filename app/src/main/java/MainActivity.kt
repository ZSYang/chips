// MainActivity.kt
package com.lcurase.chips.util

import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.lcurase.chips.server.MyHttpServer
import java.io.IOException
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale

class MainActivity : ComponentActivity() {

    private lateinit var httpServer: MyHttpServer
    private var serverPort = 8080
    private var showQrDialog by mutableStateOf(false)
    private var qrBitmap by mutableStateOf<android.graphics.Bitmap?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 启动本地服务器
        try {
            httpServer = MyHttpServer(this, serverPort)
            httpServer.start()
            Toast.makeText(this, "服务器启动在端口 $serverPort", Toast.LENGTH_SHORT).show()
        } catch (e: IOException) {
            Toast.makeText(this, "服务器启动失败: ${e.message}", Toast.LENGTH_LONG).show()
            e.printStackTrace()
        }

        setContent {
            PokerChipsApp()
        }
    }

    @Composable
    fun PokerChipsApp() {
        val context = LocalContext.current
        val ipAddress = NetworkUtil.getLocalIpAddress(context)

        MaterialTheme {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("筹码管理系统", style = MaterialTheme.typography.h6, color = Color.Black)
                    Spacer(modifier = Modifier.width(20.dp))
                    Button(
                        onClick = {
                            if (ipAddress == null) {
                                Toast.makeText(context, "无法获取本机IP，请连接Wi-Fi", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            val url = "http://$ipAddress:$serverPort"
                            qrBitmap = QRCodeUtil.generate(url)
                            showQrDialog = true
                        }
                    ) {
                        Text("生成房间二维码")
                    }

                }

                // 内嵌 WebView 显示当前页面
                Box(modifier = Modifier.weight(1f)) {
                    val localIp = ipAddress ?: "localhost"
                    val url = "http://$localIp:$serverPort"

                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                webViewClient = WebViewClient()
                                loadUrl(url)
                            }
                        },
                        update = { webView ->
                            webView.loadUrl(url) // 支持更新
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // 二维码弹窗（Compose Dialog）
            if (showQrDialog && qrBitmap != null) {
                AlertDialog(
                    onDismissRequest = { showQrDialog = false },
                    title = { Text("扫描加入房间") },
                    text = {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(0.dp, 20.dp),
                        ) {
                            Text(
                                text = "请使用其他设备浏览器扫描",
                                color = Color.Gray
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Box(modifier = Modifier.size(100.dp)) {
                                Image(
                                    bitmap = qrBitmap!!.asImageBitmap(),
                                    contentDescription = "QR Code",
                                    modifier = Modifier
                                        .height(250.dp)
                                        .width(250.dp),
                                    contentScale = ContentScale.Fit
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showQrDialog = false }) {
                            Text("关闭")
                        }
                    },
                    dismissButton = null
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            httpServer.stop()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}