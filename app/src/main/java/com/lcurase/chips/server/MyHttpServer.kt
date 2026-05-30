package com.lcurase.chips.server

import android.content.Context
import android.util.JsonWriter
import android.util.Log
import com.google.gson.Gson
import com.lcurase.chips.util.NetworkUtil
import com.lcurase.chips.util.com.lcurase.chips.data.AppDatabase
import com.lcurase.chips.util.com.lcurase.chips.data.User
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs


class MyHttpServer(private val context: Context, port: Int) : NanoHTTPD(port) {

    private val TAG: String = "MyHttpServer"
    private val userDao = AppDatabase.getUserDatabase(context).userDao()
    private val recordDao = AppDatabase.getUserDatabase(context).recordDao()
    private val filesDir: File = context.filesDir
    private val gameManager = GameManager(context)

    private val prefs by lazy {
        context.getSharedPreferences("MyHttpServerPrefs", Context.MODE_PRIVATE)
    }

    private val TEMP_TOTAL_KEY = "temp_total_key"

    private fun getTempTotalFromPrefs(): Int {
        return prefs.getInt(TEMP_TOTAL_KEY, 0) // 默认为 0
    }

    private var tempTotal: Int = getTempTotalFromPrefs() // 启动时从 SP 读取

    fun editTempTotal(delta: Int) {
        tempTotal += delta
        saveTempTotal()
    }

    fun clearTempTotal() {
        tempTotal = 0
        saveTempTotal()
    }

    fun addLog(logEntry: String) {
        runBlocking {
            val record = com.lcurase.chips.util.com.lcurase.chips.data.Record(
                uid = -1,
                total = tempTotal,
                logMessage = logEntry,
            )
            recordDao.insert(record)
        }
    }

    // 🔍 获取当前 tempTotal
    fun getCurrentTempTotal(): Int {
        return tempTotal
    }

    // 💾 保存到 SharedPreferences
    private fun saveTempTotal() {
        prefs.edit()
            .putInt(TEMP_TOTAL_KEY, tempTotal)
            .apply()
    }

    override fun serve(session: IHTTPSession): Response? {
        try {
            return when (session.uri) {
                "/" -> serveHtml("index.html")
                "/index.html" -> serveHtml("index.html")
                "/points.html" -> serveHtml("points.html")
                "/poker.html" -> serveHtml("poker.html")
                "/common.js" -> serveAsset("common.js", "application/javascript")
                "/mock.js" -> serveAsset("mock.js", "application/javascript")
                "/global.css" -> serveAsset("global.css", "text/css")
                "/api/user" -> serveUserJson(session)
                "/api/users" -> serveUsersJson()
                "/api/deleteUsers" -> deleteUsers()
                "/api/update" -> handleUpdate(session)
                "/api/upload-avatar" -> serveUploadAvatar(session)
                "/api/logs" -> fetchRecentLogs()
                "/api/allLogs" -> fetchLogs()
                "/api/clear" -> clearData()
                "/api/rank" -> fetchRank()
                "/api/deleteNoName" -> deleteNoName()
                "/admin.html" -> serveHtml("admin.html")
                "/api/dashboard" -> handleDashboard()
                "/api/game/state" -> handleGameState(session)
                "/api/game/bet" -> handleGameBet(session)
                "/api/game/reclaim" -> handleGameReclaim(session)
                "/api/game/check" -> handleGameCheck(session)
                "/api/game/allin" -> handleGameAllIn(session)
                "/api/game/fold" -> handleGameFold(session)
                "/api/game/nextRound" -> handleGameNextRound(session)
                "/api/game/prevRound" -> handleGamePrevRound(session)
                "/api/game/settle" -> handleGameSettle(session)
                "/api/game/new" -> handleGameNew(session)
                "/api/game/removePlayer" -> handleGameRemovePlayer(session)
                "/api/game/init" -> handleGameInit(session)
                else -> {
                    if (session.uri.startsWith("/files/")) {
                        return serveFile(session.uri)
                    }
                    newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "serve: ", e)
            return newFixedLengthResponse(
                Response.Status.INTERNAL_ERROR,
                "text/plain",
                "Server Error"
            );
        }
    }

    private val tempDir by lazy {
        File("temp_uploads").apply { if (!exists()) mkdirs() }
    }

    private val uploadDir by lazy {
        File("uploads").apply { if (!exists()) mkdirs() }
    }

    private fun jsonResponse(data: Map<String, Any?>): Response {
        val json = Gson().toJson(data)
        return newFixedLengthResponse(Response.Status.OK, "application/json", json).apply {
            addHeader("Access-Control-Allow-Origin", "*")
        }
    }

    private fun errorResponse(message: String): Response {
        val resp = jsonResponse(mapOf("error" to message))
        resp.status = Response.Status.BAD_REQUEST
        return resp
    }

    private fun parseBodyJson(session: IHTTPSession): JSONObject {
        val files: Map<String, String> = HashMap()
        session.parseBody(files)
        val body = files["postData"] ?: throw GameException("请求体为空")
        return JSONObject(body)
    }

    private fun gameResponse(response: Any): Response {
        val json = Gson().toJson(response)
        return newFixedLengthResponse(Response.Status.OK, "application/json", json).apply {
            addHeader("Access-Control-Allow-Origin", "*")
        }
    }

    private fun handleDashboard(): Response {
        return try {
            val users = runBlocking { userDao.getUsersSync() }
            val logs = runBlocking { recordDao.getRecentLogsWithUserInfo(5000) }
            val userMaps = users.map { user ->
                mapOf(
                    "id" to user.id,
                    "name" to user.name,
                    "avatarUrl" to user.avatarUrl,
                    "personalScore" to user.personalScore,
                    "borrowScore" to user.borrowScore
                )
            }
            val logMaps = logs.map { log ->
                mapOf(
                    "id" to log.id,
                    "userId" to log.userId,
                    "userName" to (log.userName ?: "未知"),
                    "logMessage" to log.logMessage,
                    "spent" to log.spent,
                    "timestamp" to log.timestamp
                )
            }
            val data = mapOf(
                "totalUsers" to users.size,
                "totalLogs" to logs.size,
                "currentPot" to tempTotal,
                "users" to userMaps,
                "logs" to logMaps
            )
            val json = Gson().toJson(data)
            return newFixedLengthResponse(Response.Status.OK, "application/json", json).apply {
                addHeader("Access-Control-Allow-Origin", "*")
            }
        } catch (e: Exception) {
            Log.e(TAG, "handleDashboard", e)
            return errorResponse("获取数据失败: ${e.message}")
        }
    }

    
    private fun handleGameState(session: IHTTPSession): Response {
        return try {
            when (session.method) {
                Method.GET -> gameResponse(gameManager.getState())
                else -> errorResponse("仅支持 GET")
            }
        } catch (e: GameException) {
            errorResponse(e.message ?: "未知错误")
        } catch (e: Exception) {
            Log.e(TAG, "handleGameState", e)
            errorResponse("获取游戏状态失败: ${e.message}")
        }
    }

    private fun handleGameRemovePlayer(session: IHTTPSession): Response {
        return try {
            when (session.method) {
                Method.POST -> {
                    val json = parseBodyJson(session)
                    val userId = json.getLong("userId")
                    gameResponse(gameManager.removePlayer(userId))
                }
                else -> errorResponse("仅支持 POST")
            }
        } catch (e: GameException) {
            errorResponse(e.message ?: "未知错误")
        } catch (e: Exception) {
            Log.e(TAG, "handleGameRemovePlayer", e)
            errorResponse("移除玩家失败: ${e.message}")
        }
    }

private fun handleGameInit(session: IHTTPSession): Response {
        return try {
            when (session.method) {
                Method.POST -> gameResponse(gameManager.initGame())
                else -> errorResponse("仅支持 POST")
            }
        } catch (e: GameException) {
            errorResponse(e.message ?: "未知错误")
        } catch (e: Exception) {
            Log.e(TAG, "handleGameInit", e)
            errorResponse("初始化牌局失败: ${e.message}")
        }
    }

    private fun handleGameBet(session: IHTTPSession): Response {
        return try {
            when (session.method) {
                Method.POST -> {
                    val json = parseBodyJson(session)
                    val userId = json.getLong("userId")
                    val amount = json.getInt("amount")
                    gameResponse(gameManager.bet(userId, amount))
                }
                else -> errorResponse("仅支持 POST")
            }
        } catch (e: GameException) {
            errorResponse(e.message ?: "未知错误")
        } catch (e: Exception) {
            Log.e(TAG, "handleGameBet", e)
            errorResponse("下注失败: ${e.message}")
        }
    }

    private fun handleGameReclaim(session: IHTTPSession): Response {
        return try {
            when (session.method) {
                Method.POST -> {
                    val json = parseBodyJson(session)
                    val userId = json.getLong("userId")
                    val amount = json.getInt("amount")
                    gameResponse(gameManager.reclaim(userId, amount))
                }
                else -> errorResponse("仅支持 POST")
            }
        } catch (e: GameException) {
            errorResponse(e.message ?: "未知错误")
        } catch (e: Exception) {
            Log.e(TAG, "handleGameReclaim", e)
            errorResponse("收回下注失败: ${e.message}")
        }
    }

    private fun handleGameCheck(session: IHTTPSession): Response {
        return try {
            when (session.method) {
                Method.POST -> {
                    val json = parseBodyJson(session)
                    val userId = json.getLong("userId")
                    gameResponse(gameManager.check(userId))
                }
                else -> errorResponse("仅支持 POST")
            }
        } catch (e: GameException) {
            errorResponse(e.message ?: "未知错误")
        } catch (e: Exception) {
            Log.e(TAG, "handleGameCheck", e)
            errorResponse("过牌失败: ${e.message}")
        }
    }

    private fun handleGameAllIn(session: IHTTPSession): Response {
        return try {
            when (session.method) {
                Method.POST -> {
                    val json = parseBodyJson(session)
                    val userId = json.getLong("userId")
                    gameResponse(gameManager.allIn(userId))
                }
                else -> errorResponse("仅支持 POST")
            }
        } catch (e: GameException) {
            errorResponse(e.message ?: "未知错误")
        } catch (e: Exception) {
            Log.e(TAG, "handleGameAllIn", e)
            errorResponse("梭哈失败: ${e.message}")
        }
    }

    private fun handleGameFold(session: IHTTPSession): Response {
        return try {
            when (session.method) {
                Method.POST -> {
                    val json = parseBodyJson(session)
                    val userId = json.getLong("userId")
                    gameResponse(gameManager.fold(userId))
                }
                else -> errorResponse("仅支持 POST")
            }
        } catch (e: GameException) {
            errorResponse(e.message ?: "未知错误")
        } catch (e: Exception) {
            Log.e(TAG, "handleGameFold", e)
            errorResponse("弃牌失败: ${e.message}")
        }
    }

    private fun handleGameNextRound(session: IHTTPSession): Response {
        return try {
            when (session.method) {
                Method.POST -> gameResponse(gameManager.nextRound())
                else -> errorResponse("仅支持 POST")
            }
        } catch (e: GameException) {
            errorResponse(e.message ?: "未知错误")
        } catch (e: Exception) {
            Log.e(TAG, "handleGameNextRound", e)
            errorResponse("进入下一轮失败: ${e.message}")
        }
    }

    private fun handleGamePrevRound(session: IHTTPSession): Response {
        return try {
            when (session.method) {
                Method.POST -> gameResponse(gameManager.prevRound())
                else -> errorResponse("仅支持 POST")
            }
        } catch (e: GameException) {
            errorResponse(e.message ?: "未知错误")
        } catch (e: Exception) {
            Log.e(TAG, "handleGamePrevRound", e)
            errorResponse("回退上一轮失败: ${e.message}")
        }
    }

    private fun handleGameSettle(session: IHTTPSession): Response {
        return try {
            when (session.method) {
                Method.POST -> {
                    val json = parseBodyJson(session)
                    val sidePotsArr = json.getJSONArray("sidePots")
                    val sidePots = mutableListOf<com.lcurase.chips.server.SettleSidePot>()
                    for (i in 0 until sidePotsArr.length()) {
                        val item = sidePotsArr.getJSONObject(i)
                        val potIndex = item.getInt("potIndex")
                        val winnerIdsArr = item.getJSONArray("winnerIds")
                        val winnerIds = mutableListOf<Long>()
                        for (j in 0 until winnerIdsArr.length()) {
                            winnerIds.add(winnerIdsArr.getLong(j))
                        }
                        sidePots.add(
                            com.lcurase.chips.server.SettleSidePot(potIndex, winnerIds)
                        )
                    }
                    gameResponse(gameManager.settle(com.lcurase.chips.server.SettleRequest(sidePots)))
                }
                else -> errorResponse("仅支持 POST")
            }
        } catch (e: GameException) {
            errorResponse(e.message ?: "未知错误")
        } catch (e: Exception) {
            Log.e(TAG, "handleGameSettle", e)
            errorResponse("结算失败: ${e.message}")
        }
    }

    private fun handleGameNew(session: IHTTPSession): Response {
        return try {
            when (session.method) {
                Method.POST -> gameResponse(gameManager.newGame())
                else -> errorResponse("仅支持 POST")
            }
        } catch (e: GameException) {
            errorResponse(e.message ?: "未知错误")
        } catch (e: Exception) {
            Log.e(TAG, "handleGameNew", e)
            errorResponse("新牌局失败: ${e.message}")
        }
    }

    fun copyFile(file: File, targetfile: File?) {
        var fis: FileInputStream? = null
        var fos: FileOutputStream? = null
        if (!file.exists()) {
            Log.e(TAG, "File not exists!")
            return
        }
        try {
            fis = FileInputStream(file)
            fos = FileOutputStream(targetfile)
            val buffer = ByteArray(1024)
            var len = 0
            while ((fis.read(buffer).also { len = it }) != -1) {
                fos.write(buffer, 0, len)
                fos.flush()
            }
        } catch (ex: Exception) {
            Log.e(TAG, "copyFile: ", ex)
        } finally {
            try {
                fis?.close()
                fos?.close()
            } catch (ex: Exception) {
                Log.e(TAG, "copyFile: ", ex)
            }
        }
    }

    private fun deleteNoName(): Response {
        return try {
            runBlocking {
                userDao.deleteByNameAndScores("匿名用户", 0, 0)
            }
            jsonResponse(
                mapOf(
                    "message" to "匿名数据已删除",
                    "status" to "success"
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "❌ 删除数据失败", e)
            errorResponse("删除数据失败: ${e.message}")
        }
    }

    private fun fetchRank(): Response {
        return try {
            val users = runBlocking {
                userDao.getUsersSync()
            }

            val rankList = users.mapIndexed { index, user ->
                mapOf(
                    "id" to user.id,
                    "name" to user.name,
                    "personalScore" to user.personalScore,
                    "avatarUrl" to user.avatarUrl,
                    "borrowScore" to user.borrowScore
                )
            }

            jsonResponse(
                mapOf(
                    "status" to "success",
                    "total" to users.size,
                    "data" to rankList
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "获取排行榜失败", e)
            errorResponse("获取排行榜失败: ${e.message}")
        }
    }

    private fun clearData(): Response {
        return try {
            runBlocking {
                recordDao.deleteLogs()
                userDao.deleteUsers()
                clearTempTotal()
                gameManager.clearGame()
            }

            jsonResponse(
                mapOf(
                    "message" to "所有数据已清空",
                    "status" to "success"
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "❌ 清空数据失败", e)
            errorResponse("清空数据失败: ${e.message}")
        }
    }

    private fun fetchRecentLogs(): Response {
        val logs = runBlocking {
            recordDao.getRecentLogsWithUserInfo()
        }
        return jsonResponse(mapOf("logs" to logs, "total" to tempTotal))
    }

    private fun fetchLogs(): Response {
        val logs = runBlocking {
            recordDao.getLogs()
        }
        return jsonResponse(mapOf("logs" to logs, "total" to tempTotal))
    }

    private fun serveUploadAvatar(session: IHTTPSession): Response {
        if (session.method != Method.POST) {
            return newFixedLengthResponse(
                Response.Status.METHOD_NOT_ALLOWED,
                "text/plain",
                "POST only"
            )
        }

        try {
            val files = mutableMapOf<String, String>()
            session.parseBody(files)

            val userIdStr = session.parameters["userid"]?.firstOrNull()
                ?: session.parameters["userId"]?.firstOrNull()
            val userId =
                userIdStr?.toLongOrNull() ?: return errorResponse("Missing or invalid userId")

            val params = session.parameters
            var fileName = ""
            for ((paramsKey, _) in params) {
                if (paramsKey.contains("avatar")) {
                    val tmpFilePath = files[paramsKey]
                    if (tmpFilePath != null) {
                        val tmpFile = File(tmpFilePath)
                        fileName = "avatar${userId}.jpg"
                        val targetFile = File(filesDir, fileName)
                        Log.d(TAG, tmpFile.absoluteFile.toString() + "<>" + targetFile.absoluteFile)
                        copyFile(tmpFile, targetFile)
                    }
                }
            }

            val ipAddress = NetworkUtil.getLocalIpAddress(context)
            val serverUrl = "http://$ipAddress:8080"
            val fileUrl = "$serverUrl/files/$fileName"
            val user = runBlocking { userDao.getUserById(userId) }
            val updatedUser = user?.copy(
                avatarUrl = fileUrl

            )
            runBlocking {
                updatedUser?.let {
                    userDao.update(updatedUser)
                }
            }

            val responseData = mapOf(
                "url" to fileUrl,
                "userId" to userId,
                "message" to "Avatar uploaded and user updated"
            )
            Log.d(TAG, "serveUploadAvatar: $responseData")
            return jsonResponse(responseData)

        } catch (e: Exception) {
            Log.e(TAG, "serveUploadAvatar: ", e)
            return errorResponse("Upload failed: ${e.message}")
        }
    }

    private fun handleUpdate(session: IHTTPSession): Response {
        if (session.method != Method.POST) {
            return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "")
        }
        return try {
            session.headers["content-type"] = "text/plain; charset=UTF-8"
            val files: Map<String, String> = HashMap()
            session.parseBody(files)
            val body =
                files["postData"] ?: return newFixedLengthResponse(
                    Response.Status.METHOD_NOT_ALLOWED,
                    MIME_PLAINTEXT,
                    ""
                )
            val json = JSONObject(body)
            val userId = json.getLong("userId")
            var delta = json.optInt("delta", 0)
            val name = json.optString("name", "-1") // 可选字段，默认值
            val type = json.optString("type", "")  // reclaim-收回 borrow-借贷 spend-支出
            var user = runBlocking { userDao.getUserById(userId) }

            if (user == null) {
                val newUser = User(
                    name = "匿名用户",
                    avatarUrl = "", // 可以后续设置
                    personalScore = 0, // 初始分就是 delta
                )
                var id: Long = -1
                runBlocking {
                    id = userDao.insert(newUser)
                    Log.d(TAG, "insert user: $id")
                }
                user = newUser.copy(id = id)
            }

            if (name != "-1") {
                user = user.copy(name = name)
            }
            if (delta != 0 && type != "") {
                val action =
                    if (type == "reclaim") "收回" else if (type == "spend") "支出" else "借贷"
                val logEntry = " $action ${abs(delta)}"

                if (type == "spend") {
                    delta = -delta
                }
                val borrowScore = if (type == "borrow") abs(delta) else 0
                user = user.copy(
                    personalScore = user.personalScore + delta,
                    borrowScore = borrowScore + user.borrowScore
                )

                runBlocking {
                    if (type != "borrow") {
                        Log.d(TAG, "handleUpdate: $delta")
                        if (type == "spend") {
                            editTempTotal(abs(delta))
                        } else {
                            editTempTotal(-abs(delta))
                        }

                    }
                    val record = com.lcurase.chips.util.com.lcurase.chips.data.Record(
                        spent = delta,
                        uid = userId,
                        total = tempTotal,
                        logMessage = logEntry,
                    )
                    recordDao.insert(record)
                }
            }

            runBlocking {
                userDao.update(user)
            }
            val responseData = JSONObject().apply {
                put("id", user.id)
                put("name", user.name)
                put("personalScore", user.personalScore)
            }

            // 返回成功
            val response =
                newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, responseData.toString())
            response.addHeader("Access-Control-Allow-Origin", "*")
            response
        } catch (e: Exception) {
            Log.e(TAG, "handleUpdate: ", e)
            newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Server Error")
        }
    }

    private fun serveHtml(filename: String = "index.html"): Response {
        val externalHtmlFile = File(filesDir, filename)
        
        if (externalHtmlFile.exists()) {
            Log.d(TAG, "Loading HTML from external storage: ${externalHtmlFile.absolutePath}")
            val html = externalHtmlFile.readText()
            return newFixedLengthResponse(Response.Status.OK, "text/html; charset=UTF-8", html).apply {
                addHeader("Cache-Control", "no-cache")
            }
        }
        
        Log.d(TAG, "Loading HTML from assets: $filename")
        val html = context.assets.open(filename).bufferedReader().use { it.readText() }
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=UTF-8", html)
    }

    private fun serveAsset(filename: String, mimeType: String): Response {
        Log.d(TAG, "Loading asset: $filename")
        val content = context.assets.open(filename).bufferedReader().use { it.readText() }
        return newFixedLengthResponse(Response.Status.OK, mimeType, content).apply {
            addHeader("Cache-Control", "no-cache")
        }
    }

    private fun serveUserJson(session: IHTTPSession): Response {
        val queryParams = session.parameters
        val userIdStr = queryParams["userid"]?.firstOrNull() // 注意：key 是小写！
            ?: queryParams["userId"]?.firstOrNull()         // 或支持驼峰
            ?: queryParams["user_id"]?.firstOrNull()

        val userId = userIdStr?.toLongOrNull()
        var user: User? = try {
            runBlocking {
                userId?.let { userDao.getUserById(it) } // ✅ 返回的是 User? (可能是 null)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading user with id=$userId", e)
            null
        }
        if (user == null) {
            // 🔥 用户不存在：插入新用户
            val newUser = User(
                name = "匿名用户",
                avatarUrl = "", // 可以后续设置
                personalScore = 0, // 初始分就是 delta
            )
            var id: Long = -1
            runBlocking {
                id = userDao.insert(newUser)
                Log.d(TAG, "insert user: $id")
            }
            user = newUser.copy(id = id)
        }
        val json = userToJson(user)
        return newFixedLengthResponse(Response.Status.OK, "application/json", json).apply {
            addHeader("Access-Control-Allow-Origin", "*")
        }
    }

    private fun serveUsersJson(): Response {
        val users: List<User> = try {
            runBlocking {
                userDao.getUsersSync()
            }
        } catch (e: Exception) {
            emptyList()
        }
        val userMaps = users.map { user ->
            mapOf(
                "id" to user.id,
                "name" to user.name,
                "avatarUrl" to user.avatarUrl,
                "personalScore" to user.personalScore,
                "borrowScore" to user.borrowScore
            )
        }
        val json = Gson().toJson(userMaps)
        return newFixedLengthResponse(Response.Status.OK, "application/json", json).apply {
            addHeader("Access-Control-Allow-Origin", "*")
        }
    }

    private fun deleteUsers(): Response? {
        try {
            runBlocking {
                userDao.deleteUsers()
            }
        } catch (_: Exception) {
            return newFixedLengthResponse(
                Response.Status.FORBIDDEN,
                MIME_PLAINTEXT,
                "delete fail"
            )
        }
        return newFixedLengthResponse(
            Response.Status.OK,
            MIME_PLAINTEXT,
            "delete success"
        )
    }

    private fun usersToJson(users: List<User>): String {
        val writer = StringWriter()
        val json = JsonWriter(writer)
        json.beginArray()
        users.forEach {
            json.beginObject()
            json.name("id").value(it.id)
            json.name("name").value(it.name)
            json.name("avatarUrl").value(it.avatarUrl)
            json.name("personalScore").value(it.personalScore)
            json.endObject()
        }
        json.endArray()
        json.close()
        return writer.toString()
    }

    private fun userToJson(user: User): String {
        val writer = StringWriter()
        val json = JsonWriter(writer)
        json.beginObject()
        json.name("id").value(user.id)
        json.name("name").value(user.name)
        json.name("avatarUrl").value(user.avatarUrl)
        json.name("personalScore").value(user.personalScore)
        json.name("borrowScore").value(user.borrowScore)
        json.endObject()
        json.close()
        return writer.toString()
    }

    private fun serveFile(uri: String): Response {
        return try {
            val fileName = uri.substring("/files/".length)
            val file = File(this.filesDir, fileName)
            if (!file.exists()) {
                return newFixedLengthResponse(
                    Response.Status.NOT_FOUND,
                    MIME_PLAINTEXT,
                    "File not found"
                )
            }

            val inputStream = FileInputStream(file)
            val mimeType = getMimeType(fileName)
            val response = newFixedLengthResponse(
                Response.Status.OK,
                mimeType,
                inputStream,
                file.length()
            )
            response.addHeader("Access-Control-Allow-Origin", "*")
            response.addHeader("Cache-Control", "no-cache")
            response
        } catch (e: Exception) {
            e.printStackTrace()
            newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "File Error")
        }
    }

    // 根据文件名判断 MIME 类型
    private fun getMimeType(fileName: String): String {
        return when {
            fileName.endsWith(".jpg", true) || fileName.endsWith(".jpeg", true) -> "image/jpeg"
            fileName.endsWith(".png", true) -> "image/png"
            fileName.endsWith(".gif", true) -> "image/gif"
            else -> "image/*"
        }
    }
}