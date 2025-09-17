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
    private val userDao = AppDatabase.getDatabase(context).userDao()
    private val filesDir: File = context.filesDir

    override fun serve(session: IHTTPSession): Response? {
        return when (session.uri) {
            "/" -> serveHtml()
            "/api/user" -> serveUserJson(session)
            "/api/users" -> serveUsersJson()
            "/api/deleteUsers" -> deleteUsers()
            "/api/update" -> handleUpdate(session)
            "/api/upload-avatar" -> serveUploadAvatar(session)
            else -> {
                if (session.uri.startsWith("/files/")) {
                    return serveFile(session.uri)
                }
                newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not Found")
            }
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
        return newFixedLengthResponse(json).apply {
            addHeader("Access-Control-Allow-Origin", "*")
            addHeader("Content-Type", "application/json")
        }
    }

    private fun errorResponse(message: String): Response {
        return jsonResponse(mapOf("error" to message)).apply {
            status = Response.Status.BAD_REQUEST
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
                android.util.Log.e(TAG, "copyFile: ", ex)
            }
        }
    }

    private fun serveUploadAvatar(session: IHTTPSession): Response {
        if (session.method != Method.POST) {
            return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, "text/plain", "POST only")
        }

        try {
            val files = mutableMapOf<String, String>()
            session.parseBody(files)

            val userIdStr = session.parameters["userid"]?.firstOrNull()
                ?: session.parameters["userId"]?.firstOrNull()
            val userId = userIdStr?.toIntOrNull() ?: return errorResponse("Missing or invalid userId")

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

//            val body = session.inputStream.bufferedReader().use { it.readText() }
//            Log.d(TAG, "📄 请求体内容: '$body'") // 看看是不是空字符串
//            if (body.isEmpty()) {
//                Log.e(TAG, "⚠️ 请求体为空！可能是前端没传数据，或 Content-Type 不对")
//            }
//            val json = JSONObject(body)
            session.headers["content-type"] = "text/plain; charset=UTF-8"
            val files: Map<String, String> = HashMap()
            session.parseBody(files)
            val body =
                files["postData"] ?: return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "")
            val json = JSONObject(body)
            val userId = json.getInt("userId")
            val delta = json.optInt("delta", 0) // 正数为“收回”，负数为“支出”
            val name = json.optString("name", "-1") // 可选字段，默认值

            var user = runBlocking { userDao.getUserById(userId) }

            if (name != "-1") {
                user = user?.copy(name = name)
            }
            if (delta != 0) {
                val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                val action = if (delta > 0) "收回" else "支出"
                val logEntry = "$now  $name $action ${abs(delta)}\n"

                user = user?.copy(
                    personalScore = user.personalScore + delta,
                    spent = if (delta < 0) user.spent + abs(delta) else user.spent,
                    reclaimed = if (delta > 0) user.reclaimed + delta else user.reclaimed,
                    logs = (user.logs ?: "") + logEntry
                )
            }

            runBlocking {
                if (user != null) {
                    userDao.update(user)
                }
            }
            val responseData = JSONObject().apply {
                if (user != null) {
                    put("id", user.id)
                    put("name", user.name)
                    put("personalScore", user.personalScore)
                    put("spent", user.spent)
                    put("reclaimed", user.reclaimed)
                    put("logs", user.logs)
                }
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

    private fun serveHtml(): Response {
        val html = context.assets.open("index.html").bufferedReader().use { it.readText() }
        return newFixedLengthResponse(html)
    }

    private fun serveUserJson(session: IHTTPSession): Response {
        val queryParams = session.parameters
        val userIdStr = queryParams["userid"]?.firstOrNull() // 注意：key 是小写！
            ?: queryParams["userId"]?.firstOrNull()         // 或支持驼峰
            ?: queryParams["user_id"]?.firstOrNull()

        val userId = userIdStr?.toIntOrNull()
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
                spent = 0,
                reclaimed = 0,
                logs = ""
            )
            var id: Long = -1
            runBlocking {
                id = userDao.insert(newUser)
                Log.d(TAG, "insert user: $id")
            }
            user = newUser.copy(id = id)
        }
        val json = userToJson(user)
        return newFixedLengthResponse(json).apply {
            addHeader("Access-Control-Allow-Origin", "*")
            addHeader("Content-Type", "application/json")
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
        val json = usersToJson(users)
        return newFixedLengthResponse(json).apply {
            addHeader("Access-Control-Allow-Origin", "*")
            addHeader("Content-Type", "application/json")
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
            json.name("spent").value(it.spent)
            json.name("reclaimed").value(it.reclaimed)
            json.name("logs").value(it.logs)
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
        json.name("spent").value(user.spent)
        json.name("reclaimed").value(user.reclaimed)
        json.name("logs").value(user.logs)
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