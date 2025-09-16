package com.lcurase.chips.server

// server/MyHttpServer.kt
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
import java.io.IOException
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.logging.Logger
import kotlin.math.abs


class MyHttpServer(private val context: Context, port: Int) : NanoHTTPD(port) {

    private val TAG: String = "MyHttpServer"
    private val userDao = AppDatabase.getDatabase(context).userDao()
    private val filesDir: File = context.filesDir

    override fun serve(session: IHTTPSession): Response {
        return when (session.uri) {
            "/" -> serveHtml()
            "/api/user" -> serveUserJson(session)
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
            Log.e(TAG, "File not exists!", )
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
        }finally {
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
            // ✅ 1. 解析 multipart 表单
            val files = mutableMapOf<String, String>()
            session.parseBody(files)

            val userIdStr = session.parameters["userid"]?.firstOrNull()
                ?: session.parameters["userId"]?.firstOrNull()
            val userId = userIdStr?.toIntOrNull() ?: return errorResponse("Missing or invalid userId")

            val params = session.parameters
            var fileName = ""
            for ((paramsKey, _) in params) {
                //"file"是上传文件参数的key值
                if (paramsKey.contains("avatar")) {
                    val tmpFilePath = files[paramsKey]
                    //可以直接拿上传的文件名保存，也可以解析一下然后自己命名保存
                    if (tmpFilePath != null) {
                        val tmpFile = File(tmpFilePath)
                        //targetFile是你要保存的file，这里是保存在SD卡的根目录（需要获取文件读写权限）
                        fileName = "user_avatar_${userId}.jpg"
                        val targetFile = File(filesDir, fileName)
                        Log.d(TAG,tmpFile.absoluteFile.toString() + "<>" + targetFile.absoluteFile)
                        //a copy file methoed just what you like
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

            // ✅ 8. 返回成功响应（可返回用户信息）
            val responseData = mapOf(
                "url" to fileUrl,
                "userId" to userId,
                "message" to "Avatar uploaded and user updated"
            )
            return jsonResponse(responseData)

        } catch (e: Exception) {
            e.printStackTrace()
            return errorResponse("Upload failed: ${e.message}")
        }
    }

    private fun handleUpdate(session: IHTTPSession): Response {
        if (session.method != Method.POST) {
            return newFixedLengthResponse(Response.Status.METHOD_NOT_ALLOWED, MIME_PLAINTEXT, "")
        }

        return try {
            val body = session.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)

            val userId = json.getInt("userId")
            val delta = json.getInt("delta") // 正数为“收回”，负数为“支出”
            val name = json.optString("name", "匿名用户") // 可选字段，默认值

            // ✅ 查询用户
            val user = runBlocking { userDao.getUserById(userId) }

            val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            val action = if (delta > 0) "收回" else "支出"
            val logEntry = "$now  $name $action ${abs(delta)}\n"

            val finalUser: User
            if (user == null) {
                // 🔥 用户不存在：插入新用户
                val newUser = User(
                    name = name,
                    avatarUrl = "", // 可以后续设置
                    personalScore = delta, // 初始分就是 delta
                    spent = if (delta < 0) abs(delta) else 0,
                    reclaimed = if (delta > 0) delta else 0,
                    logs = logEntry
                )
                runBlocking {
                    userDao.insert(newUser)
                }
                finalUser = newUser
            } else {
                val updatedUser = user.copy(
                    name = name, // 允许更新名字
                    personalScore = user.personalScore + delta,
                    spent = if (delta < 0) user.spent + abs(delta) else user.spent,
                    reclaimed = if (delta > 0) user.reclaimed + delta else user.reclaimed,
                    logs = (user.logs ?: "") + logEntry
                )
                runBlocking {
                    userDao.update(updatedUser)
                }
                finalUser = updatedUser
            }
            println("✅ 用户已创建: ID=${finalUser.id}, Name=${finalUser.name}")
            val responseData = JSONObject().apply {
                put("id", finalUser.id)
                put("name", finalUser.name)
                put("personalScore", finalUser.personalScore)
                put("spent", finalUser.spent)
                put("reclaimed", finalUser.reclaimed)
                put("logs", finalUser.logs)
            }

            // 返回成功
            val response =
                newFixedLengthResponse(Response.Status.OK, MIME_PLAINTEXT, responseData.toString())
            response.addHeader("Access-Control-Allow-Origin", "*")
            response
        } catch (e: Exception) {
            e.printStackTrace()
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
            runBlocking {
                userDao.insert(newUser)
            }
            user = newUser
        }
        val json = userToJson(user)
        return newFixedLengthResponse(json).apply {
            addHeader("Access-Control-Allow-Origin", "*")
            addHeader("Content-Type", "application/json")
        }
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