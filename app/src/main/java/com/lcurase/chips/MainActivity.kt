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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import com.lcurase.chips.server.MyHttpServer
import com.lcurase.chips.util.NetworkUtil
import com.lcurase.chips.util.QRCodeUtil
import com.lcurase.chips.util.com.lcurase.chips.data.AppDatabase
import com.lcurase.chips.util.com.lcurase.chips.data.User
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
    private var showControlDialog by mutableStateOf(false)
    private var qrBitmap by mutableStateOf<Bitmap?>(null)
    private var selectedMode by mutableStateOf<String?>(null)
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

        @JavascriptInterface
        fun goBackToModeSelect() {
            val act = activityRef.get() ?: return
            act.runOnUiThread {
                act.goBackToModeSelect()
            }
        }
    }

    fun goBackToModeSelect() {
        selectedMode = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    fun PokerChipsApp() {
        val context = LocalContext.current
        val ipAddress = NetworkUtil.getLocalIpAddress(context)
        val localIp = ipAddress ?: "localhost"
        val mode = selectedMode
        val currentUrl = if (mode != null) "http://$localIp:$serverPort/$mode.html" else "http://$localIp:$serverPort"

        MaterialTheme {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Text("积分管理系统")

                // ===== 模式未选择：显示选择界面 =====
                if (mode == null) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 40.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "选择模式",
                            style = MaterialTheme.typography.h5,
                            modifier = Modifier.padding(bottom = 24.dp)
                        )
                        Button(
                            onClick = { selectedMode = "points" },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(80.dp)
                                .padding(bottom = 12.dp),
                            colors = ButtonDefaults.buttonColors(
                                backgroundColor = Color(0xFF667eea)
                            )
                        ) {
                            Text("💰 积分模式", fontSize = MaterialTheme.typography.h6.fontSize)
                        }
                        Button(
                            onClick = { selectedMode = "poker" },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(80.dp)
                                .padding(bottom = 12.dp),
                            colors = ButtonDefaults.buttonColors(
                                backgroundColor = Color(0xFFf5576c)
                            )
                        ) {
                            Text("🃏 德扑模式", fontSize = MaterialTheme.typography.h6.fontSize)
                        }

                        Button( modifier = Modifier
                            .fillMaxWidth()
                            .height(80.dp),
                            colors = ButtonDefaults.buttonColors(
                                backgroundColor = Color(0xFFFFFFFF)
                            ), onClick = {
                            AlertDialog.Builder(context)
                                .setTitle("⚠️ 清空所有数据")
                                .setMessage("确定要清空所有用户、日志和累计数据吗？此操作不可恢复！")
                                .setPositiveButton("确认") { _, _ ->
                                    val url = "http://localhost:$serverPort/api/clear"
                                    Thread {
                                        try {
                                            URL(url).openConnection().getInputStream().bufferedReader()
                                                .use { it.readText() }
                                            runOnUiThread {
                                                Toast.makeText(context, "✅ 数据已清空", Toast.LENGTH_SHORT).show()
                                            }
                                        } catch (e: Exception) {
                                            runOnUiThread {
                                                Toast.makeText(
                                                    context,
                                                    "❌ 清空失败: ${e.message}",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    }.start()
                                }.setNegativeButton("取消", null).show()
                        }) { Text("清空") }
                    }

//                    Row {
//                        Button(onClick = {
//                            if (ipAddress == null) {
//                                Toast.makeText(context, "无法获取本机IP，请连接Wi-Fi", Toast.LENGTH_SHORT).show()
//                                return@Button
//                            }
//                            qrBitmap = QRCodeUtil.generate("http://$ipAddress:$serverPort")
//                            showQrDialog = true
//                        }) { Text("房间二维码") }
//                        Button(modifier = Modifier.padding(start = 10.dp), onClick = { showControlDialog = true }) { Text("调控") }
//                        Button(modifier = Modifier.padding(start = 10.dp), onClick = {
//                            AlertDialog.Builder(context)
//                                .setTitle("⚠️ 清空所有数据")
//                                .setMessage("确定要清空所有用户、日志和累计数据吗？此操作不可恢复！")
//                                .setPositiveButton("确认") { _, _ ->
//                                    val url = "http://localhost:$serverPort/api/clear"
//                                    Thread {
//                                        try {
//                                            URL(url).openConnection().getInputStream().bufferedReader().use { it.readText() }
//                                            runOnUiThread { Toast.makeText(context, "✅ 数据已清空", Toast.LENGTH_SHORT).show() }
//                                        } catch (e: Exception) {
//                                            runOnUiThread { Toast.makeText(context, "❌ 清空失败: ${e.message}", Toast.LENGTH_LONG).show() }
//                                        }
//                                    }.start()
//                                }.setNegativeButton("取消", null).show()
//                        }) { Text("清空") }
//                    }
                }

                // ===== 模式已选择：显示 WebView =====
                if (mode != null) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { selectedMode = null }) {
                            Text("← 切换模式")
                        }
                        Button(onClick = {
                            if (ipAddress == null) {
                                Toast.makeText(context, "无法获取本机IP", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            qrBitmap = QRCodeUtil.generate("http://$ipAddress:$serverPort/$mode.html")
                            showQrDialog = true
                        }) { Text("二维码") }
                        Button(onClick = { showControlDialog = true }) { Text("调控") }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        AndroidView(
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    webViewClient = object : WebViewClient() {
                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            super.onPageFinished(view, url)
                                            webView.evaluateJavascript(
                                                "window.serverUrl = 'http://$localIp:$serverPort';",
                                                null
                                            )
                                            webView.evaluateJavascript("window.appMode = true;", null)
                                        }
                                    }
                                    this@MainActivity.webView = this
                                    addJavascriptInterface(WebAppInterface(this@MainActivity), "Android")
                                    loadUrl(currentUrl)
                                }
                            },
                            update = { wv -> wv.loadUrl(currentUrl) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            // 二维码弹窗
            if (showQrDialog && qrBitmap != null) {
                AlertDialog(
                    onDismissRequest = { showQrDialog = false },
                    title = { Text(if (mode != null) "扫码加入${if (mode == "poker") "德扑" else "积分"}模式" else "扫描加入房间") },
                    text = {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(0.dp, 20.dp)
                        ) {
                            Text(text = "请使用其他设备浏览器扫描", color = Color.Gray)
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
                    confirmButton = { TextButton(onClick = { showQrDialog = false }) { Text("关闭") } }
                )
            }

            // 调控对话框
            if (showControlDialog) {
                ControlDialog(
                    onDismiss = { showControlDialog = false },
                    context = context, userDao = userDao, httpServer = httpServer,
                    onAction = { if (mode != null) webView.reload() }
                )
            }
        }
    }

    @Composable
    fun ControlDialog(
        onDismiss: () -> Unit,
        context: Context,
        userDao: UserDao,
        httpServer: MyHttpServer,
        onAction: () -> Unit
    ) {
        val TAG = "ControlDialog"
        var users by remember { mutableStateOf<List<User>>(emptyList()) }
        var isLoading by remember { mutableStateOf(true) }
        var newName by remember { mutableStateOf("") }
        var newScore by remember { mutableStateOf("") }
        var newBorrow by remember { mutableStateOf("") }

        fun loadUsers() {
            try {
                val userList = runBlocking {
                    userDao.getUsersSync()
                }
                users = userList
            } catch (e: Exception) {
                Log.e(TAG, "加载用户失败", e)
                Toast.makeText(context, "加载用户失败", Toast.LENGTH_SHORT).show()
            }
        }

        LaunchedEffect(Unit) {
            loadUsers()
            isLoading = false
        }

        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("用户调控面板") },
            text = {
                Column(modifier = Modifier.width(400.dp)) {
                    if (isLoading) {
                        CircularProgressIndicator()
                    } else {
//                        LazyColumn(modifier = Modifier.height(300.dp)) {
//                            items(users.size) { index ->
//                                val user = users[index]
//                                UserRow(
//                                    user = user,
//                                    onDelete = {
//                                        try {
//                                            runBlocking { userDao.deleteById(it.id) }
//                                            loadUsers()
//                                            onAction()
//                                            Toast.makeText(context, "已删除用户", Toast.LENGTH_SHORT)
//                                                .show()
//                                        } catch (e: Exception) {
//                                            Log.e(TAG, "删除用户失败", e)
//                                            Toast.makeText(context, "删除失败", Toast.LENGTH_SHORT)
//                                                .show()
//                                        }
//                                    },
//                                    onEdit = { updatedUser ->
//                                        try {
//                                            runBlocking { userDao.update(updatedUser) }
//                                            httpServer.editTempTotal(0)
//                                            loadUsers()
//                                            onAction()
//                                            Toast.makeText(context, "已更新", Toast.LENGTH_SHORT)
//                                                .show()
//                                        } catch (e: Exception) {
//                                            Log.e(TAG, "更新用户失败", e)
//                                            Toast.makeText(context, "更新失败", Toast.LENGTH_SHORT)
//                                                .show()
//                                        }
//                                    }
//                                )
//                            }
//                        }
                        var selectedUser by remember { mutableStateOf(users.firstOrNull()) }
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                        ) {
                            items(users.size) { index ->
                                val user = users[index]
                                val isSelected = selectedUser?.id == user.id
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (isSelected) MaterialTheme.colors.primary.copy(0.12f) else Color.Transparent)
                                        .clickable {
                                            selectedUser = user
                                        }
                                        .padding(16.dp)
                                ) {
                                    Text(
                                        text = user.name,
                                        color = if (isSelected) MaterialTheme.colors.primary else Color.Black,
                                    )
                                }
                            }
                        }

                        Box {
                            if (selectedUser != null) {
                                UserRow(
                                    user = selectedUser!!,
                                    onDelete = {
                                        try {
                                            runBlocking { userDao.deleteById(it.id) }
                                            loadUsers()
                                            onAction()
                                            httpServer.addLog("服务器删除用户${it.name}")
                                            Toast.makeText(context, "已删除用户", Toast.LENGTH_SHORT)
                                                .show()
                                        } catch (e: Exception) {
                                            Log.e(TAG, "删除用户失败", e)
                                            Toast.makeText(context, "删除失败", Toast.LENGTH_SHORT)
                                                .show()
                                        }
                                    },
                                    onEdit = { updatedUser ->
                                        try {
                                            runBlocking { userDao.update(updatedUser) }
                                            loadUsers()
                                            onAction()
                                            httpServer.addLog("服务器更新用户${updatedUser.name}，个人积分${updatedUser.personalScore}，借贷${updatedUser.borrowScore}")
                                            Toast.makeText(context, "已更新", Toast.LENGTH_SHORT)
                                                .show()
                                        } catch (e: Exception) {
                                            Log.e(TAG, "更新用户失败", e)
                                            Toast.makeText(context, "更新失败", Toast.LENGTH_SHORT)
                                                .show()
                                        }
                                    }
                                )
                            } else {
                                Text("暂无用户信息", color = Color.Gray)
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // 添加新用户
                        Column {
                            OutlinedTextField(
                                value = newName,
                                onValueChange = { newName = it },
                                label = { Text("姓名") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(onClick = {
                                if (newName.isBlank()) {
                                    Toast.makeText(context, "请输入姓名", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                val score = newScore.toIntOrNull() ?: 0
                                val borrow = newBorrow.toIntOrNull() ?: 0

                                val newUser = User(
                                    name = newName,
                                    personalScore = score,
                                    borrowScore = borrow
                                )

                                try {
                                    runBlocking {
                                        userDao.insert(newUser)
                                    }
                                    loadUsers()
                                    onAction()
                                    newName = ""
                                    newScore = ""
                                    newBorrow = ""
                                    Toast.makeText(context, "用户已添加", Toast.LENGTH_SHORT).show()
                                } catch (e: Exception) {
                                    Log.e(TAG, "添加用户失败", e)
                                    Toast.makeText(context, "添加失败", Toast.LENGTH_SHORT).show()
                                }
                            }) {
                                Text("添加用户")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) {
                    Text("关闭")
                }
            }
        )
    }

    @Composable
    fun UserRow(
        user: User,
        onDelete: (User) -> Unit,
        onEdit: (User) -> Unit
    ) {
        var name by remember { mutableStateOf(user.name) }
        var score by remember { mutableStateOf(user.personalScore.toString()) }
        var borrow by remember { mutableStateOf(user.borrowScore.toString()) }

        LaunchedEffect(user) {
            name = user.name
            score = user.personalScore.toString()
            borrow = user.borrowScore.toString()
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp)
        ) {
            Column(modifier = Modifier.padding(8.dp)) {
                Text("ID:${user.id}")
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("姓名") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = score,
                    onValueChange = { score = it },
                    label = { Text("积分") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = borrow,
                    onValueChange = { borrow = it },
                    label = { Text("借贷") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                Row {
                    Button(onClick = {
                        val newScore = score.toIntOrNull() ?: 0
                        val newBorrow = borrow.toIntOrNull() ?: 0
                        onEdit(user.copy(name = name, personalScore = newScore, borrowScore = newBorrow))
                    }) {
                        Text("保存")
                    }
                    TextButton(onClick = {
                        AlertDialog.Builder(context)
                            .setTitle("⚠️ 删除${user.name}数据")
                            .setMessage("确定要删除吗？此操作不可恢复！")
                            .setPositiveButton("确认") { _, _ ->
                                onDelete(user)
                            }
                            .setNegativeButton("取消", null)
                            .show()
                    }) {
                        Text("删除")
                    }
                }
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