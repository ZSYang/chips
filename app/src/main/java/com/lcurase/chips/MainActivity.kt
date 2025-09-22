// MainActivity.kt
package com.lcurase.chips.util.com.lcurase.chips

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Log
import android.webkit.JavascriptInterface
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
import java.io.IOException
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import com.lcurase.chips.server.MyHttpServer
import com.lcurase.chips.util.NetworkUtil
import com.lcurase.chips.util.QRCodeUtil
import com.lcurase.chips.util.com.lcurase.chips.data.AppDatabase
import com.lcurase.chips.util.com.lcurase.chips.data.UserDao
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.net.URL

class MainActivity : ComponentActivity() {

    private val TAG = "MainActivity"
    private var currentAvatarUserId: Long = -1
    private lateinit var httpServer: MyHttpServer
    private var serverPort = 8080
    private var showQrDialog by mutableStateOf(false)
    private var qrBitmap by mutableStateOf<Bitmap?>(null)
    private lateinit var webView: WebView
    private lateinit var userDao: UserDao

    private lateinit var context: Context
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        context = this
        userDao = AppDatabase.getUserDatabase(this).userDao()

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

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1001 && resultCode == RESULT_OK && data != null) {
            val uri = data.data ?: return

            val userId = currentAvatarUserId
            Log.d(TAG, "onActivityResult: $currentAvatarUserId")
            if (userId.toInt() == -1) {
                Log.e(TAG, "❌ 未设置用户ID")
                return
            }

            try {
                // 1. 读取图片流
                contentResolver.openInputStream(uri).use { input ->
                    val bytes = input?.readBytes() ?: return

                    // 2. 保存到 filesDir/user_avatar_1.jpg
                    val fileName = "avatar${userId}.jpg"
                    val file = File(filesDir, fileName)
                    FileOutputStream(file).use { output ->
                        output.write(bytes)
                    }
                    // 3. 构造可访问的 URL
                    val imageUrl = "http://localhost:$serverPort/files/$fileName"
                    // 4. 更新数据库中的 avatarUrl
                    updateAvatarInDatabase(userId, imageUrl)
                    // 5. 通知所有客户端刷新头像（通过 JS）
//                    runOnUiThread {
//                        webView.evaluateJavascript("updateAvatarUrl('$imageUrl')", null)
//                    }

                    webView.evaluateJavascript("loadUsers(true);", null)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // 更新数据库
    private fun updateAvatarInDatabase(userId: Long, imageUrl: String) {
        runBlocking launch@{
            val user = userDao.getUserById(userId) ?: return@launch
            Log.d(TAG, "updateAvatarInDatabase: $userId $imageUrl")
            userDao.update(user.copy(avatarUrl = imageUrl))
        }
    }

    class WebAppInterface(private val activity: MainActivity) {
        private val TAG: String = "WebAppInterface"
        private val activityRef: WeakReference<MainActivity> = WeakReference(activity)

        @JavascriptInterface
        fun selectImage(userId: Long) {
            val activity = activityRef.get() ?: return
            activity.currentAvatarUserId = userId
            val intent = Intent(Intent.ACTION_GET_CONTENT)
            intent.type = "image/*"
            activity.startActivityForResult(intent, 1001)
        }

        @JavascriptInterface
        fun showToast(message: String) {
            Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
            Log.d(TAG, "showToast: $message")
        }

        @JavascriptInterface
        fun log(message: String) {
            Log.d(TAG, "log: $message")
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    fun PokerChipsApp() {
        val context = LocalContext.current
        val ipAddress = NetworkUtil.getLocalIpAddress(context)
        MaterialTheme {
            Column(
                modifier = Modifier
                    .fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("积分管理系统")
                Row {
                    Button(
                        onClick = {
                            if (ipAddress == null) {
                                Toast.makeText(
                                    context,
                                    "无法获取本机IP，请连接Wi-Fi",
                                    Toast.LENGTH_SHORT
                                ).show()
                                return@Button
                            }
                            val url = "http://$ipAddress:$serverPort"
                            qrBitmap = QRCodeUtil.generate(url)
                            showQrDialog = true
                        }
                    ) {
                        Text("生成房间二维码")
                    }
                    Button(
                        modifier = Modifier.padding(start = 10.dp),
                        onClick = {
                            AlertDialog.Builder(context)
                                .setTitle("⚠️ 删除匿名数据")
                                .setMessage("确定要删除匿名数据吗？此操作不可恢复！")
                                .setPositiveButton("确认") { _, _ ->
                                    // 发送清空请求到本地服务器
                                    val url = "http://localhost:$serverPort/api/deleteNoName"
                                    Thread {
                                        try {
                                            val response =
                                                URL(url).openConnection().getInputStream()
                                                    .bufferedReader().use { it.readText() }
                                            runOnUiThread {
                                                Toast.makeText(
                                                    context,
                                                    "✅ 数据已删除",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                // 刷新 WebView
                                                webView.reload()
                                            }
                                        } catch (e: Exception) {
                                            runOnUiThread {
                                                Toast.makeText(
                                                    context,
                                                    "❌ 删除失败: ${e.message}",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                            e.printStackTrace()
                                        }
                                    }.start()
                                }
                                .setNegativeButton("取消", null)
                                .show()
                        }
                    ) {
                        Text("删除匿名")
                    }
                    Button(
                        modifier = Modifier.padding(start = 10.dp),
                        onClick = {
                            AlertDialog.Builder(context)
                                .setTitle("⚠️ 清空所有数据")
                                .setMessage("确定要清空所有用户、日志和累计数据吗？此操作不可恢复！")
                                .setPositiveButton("确认") { _, _ ->
                                    // 发送清空请求到本地服务器
                                    val url = "http://localhost:$serverPort/api/clear"
                                    Thread {
                                        try {
                                            val response =
                                                URL(url).openConnection().getInputStream()
                                                    .bufferedReader().use { it.readText() }
                                            runOnUiThread {
                                                Toast.makeText(
                                                    context,
                                                    "✅ 数据已清空",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                                // 刷新 WebView
                                                webView.reload()
                                            }
                                        } catch (e: Exception) {
                                            runOnUiThread {
                                                Toast.makeText(
                                                    context,
                                                    "❌ 清空失败: ${e.message}",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                            e.printStackTrace()
                                        }
                                    }.start()
                                }
                                .setNegativeButton("取消", null)
                                .show()
                        }
                    ) {
                        Text("清空")
                    }
                }


                // 内嵌 WebView 显示当前页面
                Box(modifier = Modifier.weight(1f)) {
                    val localIp = ipAddress ?: "localhost"
                    val url = "http://$localIp:$serverPort"
                    Log.d(TAG, "PokerChipsApp: $url")
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
//                                webViewClient = WebViewClient()
                                webViewClient = object : WebViewClient() {
                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        val js = "window.serverUrl = 'http://$localIp:$serverPort';"
                                        webView.evaluateJavascript(js, null)

//                                        webView.evaluateJavascript("loadUsers();", null)
                                    }
                                }
                                this@MainActivity.webView = this
                                addJavascriptInterface(
                                    WebAppInterface(this@MainActivity),
                                    "Android"
                                ) // 👈 注册接口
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
                            Image(
                                bitmap = qrBitmap!!.asImageBitmap(),
                                contentDescription = "QR Code",
                                modifier = Modifier
                                    .height(250.dp)
                                    .width(250.dp),
                                contentScale = ContentScale.Fit
                            )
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